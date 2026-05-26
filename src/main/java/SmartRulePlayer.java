import java.util.*;

/**
 * SmartRulePlayer — deterministic, strategic heuristic player.
 * Uses phase-aware logic and avoids random playouts.
 * A strong baseline for later RL and MCTS improvement.
 */
public class SmartRulePlayer extends SPPlayer {

    private boolean verbose = false;

    public SmartRulePlayer() {
        super("SmartRulePlayer");
    }

    @Override
    public int getAction(SPState state) {
        ArrayList<SPAction> legal = state.getLegalActions();
        if (legal == null || legal.isEmpty()) return 0;

        int bestIndex = 0;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < legal.size(); i++) {
            SPAction action = legal.get(i);
            SPState next = state.clone();

            // Always take the action from the cloned state's list
            ArrayList<SPAction> nextLegal = next.getLegalActions();
            if (i >= nextLegal.size()) continue;
            SPAction actClone = nextLegal.get(i);
            actClone.take();

            double score = evaluateAction(state, next, actClone);
            if (score > bestScore) {
                bestScore = score;
                bestIndex = i;
            }
        }

        if (verbose)
            System.out.printf("Chosen %s (%.2f)%n", legal.get(bestIndex), bestScore);

        return bestIndex;
    }

    /**
     * Deterministic, phase-based scoring.
     */
    private double evaluateAction(SPState before, SPState after, SPAction action) {
        int player = before.playerTurn;
        int round = before.round;
        boolean endgame = after.isGameOver() || round >= 8;

        double score = 0.0;

        // Immediate deltas
        double dp = after.playerPoints[player] - before.playerPoints[player];
        double dr = after.playerRubles[player] - before.playerRubles[player];
        score += 2.5 * dp + 0.4 * dr;

        // Estimate economy growth
        score += 1.0 * (income(after, player) - income(before, player));

        // Heuristic for new card
        SPCard newCard = acquiredCard(before, after, player);
        if (newCard != null) {
            double cScore = cardHeuristic(newCard, before, player, round, endgame);
            score += cScore;
        }

        // Tempo reward (money buffer, not broke)
        double rubles = after.playerRubles[player];
        if (rubles >= 5) score += 1.0;
        if (rubles < 2) score -= 1.0;

        // Endgame total points bias
        if (endgame) score += after.playerPoints[player] * 0.1;

        return score;
    }

    /**
     * Card-specific heuristic.
     */
    private double cardHeuristic(SPCard c, SPState s, int player, int round, boolean endgame) {
        double val = 0.0;
        String t = c.type.toLowerCase();

        if (t.contains("worker")) {
            val = 3.0 / (1 + c.cost);
            if (endgame) val *= 0.7;
        } else if (t.contains("building")) {
            val = 0.5 * c.points + 0.3 * c.rubles;
            if (round < 4) val *= 1.2; // early buildings are okay
        } else if (t.contains("trading")) {
            val = 0.4 * c.points + 0.6 * c.rubles;
            if (round > 3) val *= 1.3;
        } else if (t.contains("aristocrat")) {
            boolean unique = isUniqueAristocrat(s, c, player);
            val = c.points * (unique ? 2.0 : 1.0) + (unique ? 4.0 : 0.0);
            if (endgame) val *= 1.5;
        } else {
            val = c.points;
        }

        // cheaper cards are generally better early
        if (round <= 3) val += 1.0 / (1 + c.cost);

        return val;
    }

    private int income(SPState s, int p) {
        int total = 0;
        for (SPCard c : s.playerWorkers.get(p)) total += c.rubles;
        for (SPCard c : s.playerBuildings.get(p)) total += c.rubles;
        for (SPCard c : s.playerAristocrats.get(p)) total += c.rubles;
        return total;
    }

    private SPCard acquiredCard(SPState before, SPState after, int player) {
        Set<SPCard> beforeSet = new HashSet<>();
        beforeSet.addAll(before.playerWorkers.get(player));
        beforeSet.addAll(before.playerBuildings.get(player));
        beforeSet.addAll(before.playerAristocrats.get(player));
        for (SPCard c : after.playerWorkers.get(player))
            if (!beforeSet.contains(c)) return c;
        for (SPCard c : after.playerBuildings.get(player))
            if (!beforeSet.contains(c)) return c;
        for (SPCard c : after.playerAristocrats.get(player))
            if (!beforeSet.contains(c)) return c;
        return null;
    }

    private boolean isUniqueAristocrat(SPState s, SPCard card, int player) {
        for (SPCard c : s.playerAristocrats.get(player))
            if (c.name.equals(card.name)) return false;
        return true;
    }

    public void setVerbose(boolean v) { this.verbose = v; }
}
