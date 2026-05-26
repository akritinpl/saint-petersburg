import java.util.*;

/**
 * PeckingOrderPlayer
 * Deterministic rule-based player for Saint Petersburg.
 * Evaluates all legal actions and picks the one with the highest heuristic score.
 */
public class PeckingOrderPlayer extends SPPlayer {

    // Tunable weights
    private double weightImmediatePoints = 3.0;
    private double weightRubleGain = 1.5;
    private double weightFutureIncome = 2.0;
    private double weightUniqueAristocrat = 5.0;
    private double weightCheapEarly = 1.8;
    private double weightBuildingTempo = 1.2;
    private double weightAristocratEndgame = 4.0;

    private boolean verbose = false;

    public PeckingOrderPlayer() {
        super("PeckingOrderPlayer");
    }

    @Override
public int getAction(SPState state) {
    ArrayList<SPAction> legal = state.getLegalActions();
    if (legal == null || legal.isEmpty()) {
        return 0;
    }

    int bestIdx = 0;
    double bestScore = Double.NEGATIVE_INFINITY;

    // Evaluate each action by applying the *corresponding* action from the *cloned* state.
    for (int i = 0; i < legal.size(); i++) {
        SPState next = state.clone();
        // IMPORTANT: fetch the i-th action from the cloned state's legal actions
        ArrayList<SPAction> nextLegal = next.getLegalActions();
        if (i >= nextLegal.size()) {
            // Defensive: if the cloned legal list is smaller for some reason, skip this index
            if (verbose) System.out.printf("Skipping index %d because cloned legal list size=%d%n", i, nextLegal.size());
            continue;
        }
        SPAction actionOnClone = nextLegal.get(i);
        // apply the action on the clone (many SPAction implementations use internal state references)
        actionOnClone.take();

        double score = scoreAction(state, next, actionOnClone);
        if (score > bestScore) {
            bestScore = score;
            bestIdx = i;
        }
        if (verbose) {
            System.out.printf("Action %d (score=%.3f): %s%n", i, score, legal.get(i).toString());
        }
    }

    // Defensive clamp: ensure returned index is valid for the *current* legal list.
    if (bestIdx < 0 || bestIdx >= legal.size()) {
        if (verbose) System.err.printf("WARNING: bestIdx (%d) out of bounds (legal size=%d). Clamping to 0.%n", bestIdx, legal.size());
        bestIdx = Math.max(0, Math.min(bestIdx, legal.size() - 1));
    }

    if (verbose) {
        System.out.printf("Chosen action index: %d (score=%.3f) legalSize=%d%n", bestIdx, bestScore, legal.size());
    }
    return bestIdx;
}

    /**
     * Heuristic scoring of an action.
     */
    private double scoreAction(SPState before, SPState after, SPAction action) {
        int player = before.playerTurn;
        int round = before.round;
        boolean isEndGame = after.isGameOver() || round >= 8;

        double score = 0.0;

        // 1. Immediate points delta
        double deltaPoints = after.playerPoints[player] - before.playerPoints[player];
        score += weightImmediatePoints * deltaPoints;

        // 2. Ruble delta
        double deltaRubles = after.playerRubles[player] - before.playerRubles[player];
        score += weightRubleGain * deltaRubles;

        // 3. Income gain approximation
        score += weightFutureIncome * estimateIncomeGain(before, after, player);

        // 4. Check if player acquired a new card
        SPCard acquired = getAcquiredCard(before, after, player);
        if (acquired != null) {
            if (acquired.isAristocrat) {
                if (isUniqueAristocrat(before, acquired, player)) {
                    score += weightUniqueAristocrat;
                } else {
                    score += weightAristocratEndgame * acquired.points;
                }
            } else if (acquired.isBuilding) {
                if (round <= 3)
                    score += weightCheapEarly / (1 + acquired.cost);
                score += weightBuildingTempo * acquired.points * 0.3;
            } else if (acquired.isWorker) {
                if (round <= 3)
                    score += weightCheapEarly / (1 + acquired.cost);
            }
        }

        // 5. Tempo: hand size and rubles
        score += tempoScore(after, player);

        // 6. Early game preference
        if (round <= 3)
            score += earlyGameBias(before, after, player);

        // 7. Endgame bonus
        if (isEndGame)
            score += endGameBias(after, player);

        return score;
    }

    // ----- Helper methods -----

    private double estimateIncomeGain(SPState before, SPState after, int player) {
        int beforeIncome = estimateTotalIncome(before, player);
        int afterIncome = estimateTotalIncome(after, player);
        return afterIncome - beforeIncome;
    }

    private int estimateTotalIncome(SPState s, int player) {
        int income = 0;
        for (SPCard c : s.playerWorkers.get(player)) income += c.rubles;
        for (SPCard c : s.playerBuildings.get(player)) income += c.rubles;
        for (SPCard c : s.playerAristocrats.get(player)) income += c.rubles;
        return income;
    }

    private SPCard getAcquiredCard(SPState before, SPState after, int player) {
        HashSet<SPCard> beforeCards = new HashSet<>();
        beforeCards.addAll(before.playerWorkers.get(player));
        beforeCards.addAll(before.playerBuildings.get(player));
        beforeCards.addAll(before.playerAristocrats.get(player));

        for (SPCard c : after.playerWorkers.get(player))
            if (!beforeCards.contains(c)) return c;
        for (SPCard c : after.playerBuildings.get(player))
            if (!beforeCards.contains(c)) return c;
        for (SPCard c : after.playerAristocrats.get(player))
            if (!beforeCards.contains(c)) return c;

        return null;
    }

    private boolean isUniqueAristocrat(SPState state, SPCard card, int player) {
        for (ArrayList<SPCard> aristos : state.playerAristocrats)
            for (SPCard c : aristos)
                if (c.name.equals(card.name))
                    return false;
        return true;
    }

    private double tempoScore(SPState s, int player) {
        int handSize = s.playerHands.get(player).size();
        double rubles = s.playerRubles[player];
        double tempo = Math.min(handSize / 5.0, 1.0) + Math.min(rubles / 10.0, 1.0);
        return tempo * 0.8;
    }

    private double earlyGameBias(SPState before, SPState after, int player) {
        SPCard acq = getAcquiredCard(before, after, player);
        if (acq == null) return 0.0;
        if (acq.isWorker || acq.isBuilding)
            return 1.0 / (1 + acq.cost);
        return 0.0;
    }

    private double endGameBias(SPState after, int player) {
        return after.playerPoints[player] * 0.5;
    }

    // Optional tuning
    public void setWeights(double wPoints, double wRubles, double wIncome, double wUnique) {
        this.weightImmediatePoints = wPoints;
        this.weightRubleGain = wRubles;
        this.weightFutureIncome = wIncome;
        this.weightUniqueAristocrat = wUnique;
    }

    public void setVerbose(boolean verbose) {
        this.verbose = verbose;
    }
}
