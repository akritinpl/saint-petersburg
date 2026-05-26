import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public class MaiNeQ extends SPPlayer {
    // MCTS parameters
    double uctC = 2.0;
    int numChanceSamples = 15;
    int numIterations = 100000;
    int playoutTerminationDepth = 4;
    //SPStateFeaturesLR1 features = new SPStateFeaturesLR1();
    MaiNeQStateFeatures features = new MaiNeQStateFeatures();
    boolean verbose = true;
    Random chanceSeedRng = new Random();
    int nodes = 0;
    private long startMs = UNKNOWN_TIME;
    int endEstimatePlayouts = 3;
    double fOpening = 1.1;

    // Q-learning parameters
    Map<Long, Double> qTable = new ConcurrentHashMap<>();
    double learningRate = 0.05;    // Alpha - increased for faster learning
    double discountFactor = 0.95;  // Gamma - higher for long-term planning
    boolean useQLearning = true;
    double qPriorWeight = 0.2;     // Weight for Q-value as prior

    // Episode tracking for proper Q-learning
    private List<StateActionPair> currentEpisode = new ArrayList<>();
    private int gamesPlayed = 0;
    private int gamesWon = 0;
    
    // Statistics
    private double totalQUpdates = 0;
    private double avgQChange = 0;

    public MaiNeQ() {
        super("MaiNeQ");
    }

    // State-action pair for episode tracking
    private static class StateActionPair {
        long stateHash;
        int action;
        int player;
        
        StateActionPair(long stateHash, int action, int player) {
            this.stateHash = stateHash;
            this.action = action;
            this.player = player;
        }
    }

    // Proper composite key generation
    private long getStateActionKey(long stateHash, int action) {
        // Use prime multiplication for better distribution
        return stateHash * 31L + action;
    }

    class SearchNode {
        public int action = 0;
        public int player = 0;
        public int exploreCount = 0;
        public double totalReward = 0.0;
        public final List<SearchNode> children = new ArrayList<>();

        public SearchNode(int action, int player) {
            this.action = action;
            this.player = player;
        }

        public double uctValue(int parentExploreCount, double uctC) {
            if (exploreCount == 0) {
                return Double.POSITIVE_INFINITY;
            }
            double avgReward = totalReward / exploreCount;
            double explorationTerm = uctC * Math.sqrt(Math.log(parentExploreCount) / exploreCount);
            return avgReward + explorationTerm;
        }

        public SearchNode bestChildByVisits() {
            return children.stream()
                    .max((a, b) -> Integer.compare(a.exploreCount, b.exploreCount))
                    .orElse(null);
        }

        public SearchNode bestChildUCT() {
            return children.stream()
                    .max((a, b) -> Double.compare(a.uctValue(exploreCount, uctC),
                            b.uctValue(exploreCount, uctC)))
                    .orElse(null);
        }

        public String toString() {
            return String.format("%d: Player: %d, Visits: %d, Total Reward: %f, Q: %.2f, Children: %d",
                    action, player, exploreCount, totalReward,
                    (exploreCount == 0 ? 0.0 : totalReward / exploreCount),
                    children.size()
            );
        }

        public String childrenStr(int parentExploreCount, double uctC) {
            StringBuilder sb = new StringBuilder();
            Comparator<SearchNode> uctComparator = (a, b) -> Double.compare(
                    a.uctValue(parentExploreCount, uctC),
                    b.uctValue(parentExploreCount, uctC)
            );
            children.stream()
                    .sorted(uctComparator.reversed())
                    .forEach(child -> {
                        sb.append(String.format("%s\n", child.toString()));
                    });
            return sb.toString();
        }

        public boolean isChanceNode() {
            return player < 0;
        }   
    }

    @Override
    public int getAction(SPState state) {
        startMs = System.currentTimeMillis();
        ArrayList<SPAction> legalActions = state.getLegalActions();
        int numLegalActions = legalActions.size();
        
        // Run MCTS search
        SearchNode root = MCTSSearch(state);
        SearchNode bestChild = root.bestChildByVisits();
        
        if (verbose) {
            System.out.println("Number of legal actions: " + numLegalActions);
            System.out.println("Root Node:\n" + root.toString());
            System.out.println("Children:\n" + root.childrenStr(root.exploreCount, uctC));
            System.out.println("Selected Action: " + bestChild.action);
            
            // Show Q-values for actions
            if (useQLearning) {
                long stateHash = MaiNeZHashing.computeHash(state);
                System.out.println("Q-values for actions:");
                for (SearchNode child : root.children) {
                    if (!child.isChanceNode()) {
                        long key = getStateActionKey(stateHash, child.action);
                        double qVal = qTable.getOrDefault(key, 0.5);
                        System.out.printf("  Action %d: Q=%.3f\n", child.action, qVal);
                    }
                }
            }
        }
        
        // Record state-action pair for episode
        if (useQLearning && bestChild != null) {
            long stateHash = MaiNeZHashing.computeHash(state);
            currentEpisode.add(new StateActionPair(stateHash, bestChild.action, state.playerTurn));
        }
        
        return bestChild != null ? bestChild.action : 0;
    }

    public SearchNode MCTSSearch(SPState rootState) {
        long turnSearchTimeMillis = 1000L;
        if (timeRemainingMillis != UNKNOWN_TIME) {
            int currentPlayer = rootState.playerTurn;
            int totalDecisions = 0;
            for (int p = 0; p < endEstimatePlayouts; p++) {
                SPState simState = rootState.clone();
                while (!simState.isGameOver()) {
                    if (simState.playerTurn == currentPlayer) {
                        totalDecisions++;
                    }
                    ArrayList<SPAction> legalActions = simState.getLegalActions();
                    int actionIndex = (int) (Math.random() * legalActions.size());
                    SPAction action = legalActions.get(actionIndex);
                    simState = action.take();
                }
            }
            double movesExpected = (double) totalDecisions / endEstimatePlayouts;
            if (verbose) {
                System.out.printf("Estimated decisions remaining: %.2f\n", movesExpected);
            }
            turnSearchTimeMillis = (long) (fOpening * timeRemainingMillis / movesExpected);
            turnSearchTimeMillis = Math.min(turnSearchTimeMillis, timeRemainingMillis / 20L);
        }
        
        int numBlockIterations = 100;
        long lastIterationBlockMillis = UNKNOWN_TIME;
        long blockStartMillis = System.currentTimeMillis();

        SearchNode rootNode = new SearchNode(0, rootState.playerTurn);
        expand(rootNode, rootState);
        nodes = 1;
        startMs = System.currentTimeMillis();

        List<SearchNode> path = new ArrayList<>();
        for (int iter = 0; iter < numIterations; iter++) {
            if ((iter + 1) % numBlockIterations == 0) {
                long currentMillis = System.currentTimeMillis();
                lastIterationBlockMillis = currentMillis - blockStartMillis;
                long elapsedMillis = currentMillis - startMs;
                if (elapsedMillis + lastIterationBlockMillis > turnSearchTimeMillis) {
                    if (verbose) {
                        System.out.printf("MCTS terminating at iteration %d due to time limit.\n", iter + 1);
                    }
                    break;
                }
                blockStartMillis = currentMillis;
            }

            SPState state = rootState.clone();
            path.clear();
            SearchNode node = rootNode;

            // Selection phase with Q-enhanced UCT
            while (!state.isGameOver()) {
                path.add(node);
                if (node.children.isEmpty()) {
                    expand(node, state);
                    break;
                }
                
                // Select next node using Q-enhanced UCT
                SearchNode nextNode = selectNodeWithQPrior(node, state);
                if (nextNode == null) break;
                
                if (nextNode.isChanceNode()) {
                    path.add(nextNode);
                    ArrayList<SPAction> legalActions = state.getLegalActions();
                    
                    if (nextNode.action >= legalActions.size()) {
                        break;
                    }
                    
                    SPAction chanceAction = legalActions.get(nextNode.action);
                    int sampleIndex = (int) (Math.random() * numChanceSamples);
                    int sampleSeed = nextNode.player + sampleIndex;
                    state = chanceAction.take(sampleSeed);
                    
                    if (sampleIndex >= nextNode.children.size()) {
                        break;
                    }
                    node = nextNode.children.get(sampleIndex);
                } else {
                    ArrayList<SPAction> legalActions = state.getLegalActions();
                    
                    if (nextNode.action >= legalActions.size()) {
                        break;
                    }
                    
                    state = legalActions.get(nextNode.action).take();
                    node = nextNode;
                }
            }
            
            // Simulation phase
            int stepsRemaining = playoutTerminationDepth;
            while (!state.isGameOver() && stepsRemaining > 0) {
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (legalActions.isEmpty()) break;
                
                int actionIndex = (int) (Math.random() * legalActions.size());
                SPAction action = legalActions.get(actionIndex);
                state = action.take();
                stepsRemaining--;
            }

            // Evaluate state
            // double[] returns = new double[state.numPlayers];
            // if (state.isGameOver()) {
            //     for (int i = 0; i < state.numPlayers; i++) {
            //         returns[i] = state.isWinner[i] ? 1.0 : 0.0;
            //     }
            // } else {
            //     double winProb = features.predict(state);
            //     if (state.playerTurn == 0) {
            //         returns[0] = winProb;
            //         returns[1] = 1.0 - winProb;
            //     } else {
            //         returns[0] = 1.0 - winProb;
            //         returns[1] = winProb;
            //     }
            // }

            // Evaluate state
double[] returns = new double[state.numPlayers];
if (state.isGameOver()) {
    for (int i = 0; i < state.numPlayers; i++) {
        returns[i] = state.isWinner[i] ? 1.0 : 0.0;
    }
} else {
    double featureWinProb = features.predict(state);
    double heuristicScore = roundAwareHeuristicEval(state);
    double heuristicWinProb = Math.max(0.0, Math.min(1.0, heuristicScore));
    
    // Combine both evaluations (adjust weights as needed)
    double combinedWinProb = 0.95* featureWinProb + 0.05 * heuristicWinProb;
    
    if (state.playerTurn == 0) {
        returns[0] = combinedWinProb;
        returns[1] = 1.0 - combinedWinProb;
    } else {
        returns[0] = 1.0 - combinedWinProb;
        returns[1] = combinedWinProb;
    }
}

            // Backpropagation
            for (int i = path.size() - 1; i >= 0; i--) {
                SearchNode n = path.get(i);
                n.exploreCount += 1;
                if (n.player >= 0) {
                    n.totalReward += returns[n.player];
                } else {
                    int actingPlayer = path.get(i + 1).player;
                    n.totalReward += returns[actingPlayer];
                }
            }
        }

        long endMillis = System.currentTimeMillis();
        if (verbose) {
            System.out.printf("MCTS completed in %d ms, %d nodes created.\n",
                    (endMillis - startMs), nodes);
        }
    
        return rootNode;
    }

    // Q-enhanced node selection - uses Q-values as priors only
    private SearchNode selectNodeWithQPrior(SearchNode node, SPState state) {
        long stateHash = MaiNeZHashing.computeHash(state);
        
        return node.children.stream()
                .max((a, b) -> Double.compare(
                    getQEnhancedUCT(a, node.exploreCount, stateHash),
                    getQEnhancedUCT(b, node.exploreCount, stateHash)))
                .orElse(null);
    }

    // Combine UCT with Q-value as prior
    private double getQEnhancedUCT(SearchNode child, int parentExploreCount, long stateHash) {
        if (child.isChanceNode()) {
            return child.uctValue(parentExploreCount, uctC);
        }
        
        if (child.exploreCount == 0) {
            // For unvisited nodes, use Q-value as initialization
            if (useQLearning) {
                long key = getStateActionKey(stateHash, child.action);
                double qValue = qTable.getOrDefault(key, 0.5); // Default to neutral
                // Return high value biased by Q-value
                return Double.POSITIVE_INFINITY - (1.0 - qValue);
            }
            return Double.POSITIVE_INFINITY;
        }
        
        // For visited nodes, add Q-value as a small prior bonus
        double avgReward = child.totalReward / child.exploreCount;
        double explorationTerm = uctC * Math.sqrt(Math.log(parentExploreCount) / child.exploreCount);
        
        if (useQLearning) {
            long key = getStateActionKey(stateHash, child.action);
            double qValue = qTable.getOrDefault(key, 0.5);
            // Q-value provides a prior that diminishes with more visits
            double qPrior = qPriorWeight * qValue / Math.sqrt(1 + child.exploreCount);
            return avgReward + explorationTerm + qPrior;
        }
        
        return avgReward + explorationTerm;
    }

    public void expand(SearchNode node, SPState state) {
        ArrayList<SPAction> legalActions = state.getLegalActions();
        int numLegalActions = legalActions.size();
        int[] actionIndices = new int[numLegalActions];
        for (int i = 0; i < numLegalActions; i++) {
            actionIndices[i] = i;
        }
        for (int i = numLegalActions - 1; i > 0; i--) {
            int j = (int) (Math.random() * (i + 1));
            int temp = actionIndices[i];
            actionIndices[i] = actionIndices[j];
            actionIndices[j] = temp;
        }

        for (int a : actionIndices) {
            SPAction action = legalActions.get(a);
            int player = state.playerTurn;
            if (action.isChanceAction()) {
                int chanceSeed = -(chanceSeedRng.nextInt(Integer.MAX_VALUE - numChanceSamples) + numChanceSamples);
                SearchNode chanceNode = new SearchNode(a, chanceSeed);
                node.children.add(chanceNode);
                nodes++;
                for (int sample = 0; sample < numChanceSamples; sample++) {
                    SearchNode childNode = new SearchNode(a, player);
                    chanceNode.children.add(childNode);
                    nodes++;
                }
            } else {
                SearchNode childNode = new SearchNode(a, player);
                node.children.add(childNode);
                nodes++;
            }
        }
    }

    // Called when game ends - performs Q-learning update
    public void gameCompleted(boolean won, int playerIndex) {
        if (!useQLearning || currentEpisode.isEmpty()) {
            return;
        }
        
        gamesPlayed++;
        if (won) gamesWon++;
        
        // Final reward
        double finalReward = won ? 1.0 : 0.0;
        
        // Backward Q-learning update through episode
        double cumulativeReturn = finalReward;
        int updatesThisGame = 0;
        double totalChange = 0;
        
        for (int i = currentEpisode.size() - 1; i >= 0; i--) {
            StateActionPair pair = currentEpisode.get(i);
            
            // Only update for the player who made this move
            if (pair.player != playerIndex) {
                cumulativeReturn *= discountFactor;
                continue;
            }
            
            long key = getStateActionKey(pair.stateHash, pair.action);
            double currentQ = qTable.getOrDefault(key, 0.5);
            
            // Q-learning update with TD(λ) style return
            double newQ = currentQ + learningRate * (cumulativeReturn - currentQ);
            qTable.put(key, newQ);
            
            // Track statistics
            totalChange += Math.abs(newQ - currentQ);
            updatesThisGame++;
            
            // Discount for next iteration
            cumulativeReturn *= discountFactor;
        }
        
        // Update statistics
        if (updatesThisGame > 0) {
            totalQUpdates += updatesThisGame;
            avgQChange = (avgQChange * (gamesPlayed - 1) + totalChange / updatesThisGame) / gamesPlayed;
        }
        
        if (verbose && gamesPlayed % 10 == 0) {
            System.out.printf("Games: %d, Win Rate: %.2f%%, Q-table size: %d, Avg Q-change: %.4f\n",
                    gamesPlayed, 100.0 * gamesWon / gamesPlayed, qTable.size(), avgQChange);
        }
        
        // Clear episode for next game
        currentEpisode.clear();
    }

    // Q-learning utility methods
    public void saveQTable(String filename) {
        try {
            java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(
                new java.io.FileOutputStream(filename));
            oos.writeObject(qTable);
            oos.close();
            System.out.println("Q-table saved with " + qTable.size() + " entries");
        } catch (Exception e) {
            System.out.println("Failed to save Q-table: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public void loadQTable(String filename) {
        try {
            java.io.ObjectInputStream ois = new java.io.ObjectInputStream(
                new java.io.FileInputStream(filename));
            qTable = (Map<Long, Double>) ois.readObject();
            ois.close();
            System.out.println("Q-table loaded with " + qTable.size() + " entries");
        } catch (Exception e) {
            System.out.println("Failed to load Q-table: " + e.getMessage());
            qTable = new ConcurrentHashMap<>();
        }
    }

    // Reset episode (call at start of new game)
    public void startNewGame() {
        currentEpisode.clear();
    }

    // Getters and setters
    public void setLearningRate(double learningRate) { 
        this.learningRate = learningRate; 
    }
    
    public void setDiscountFactor(double discountFactor) { 
        this.discountFactor = discountFactor; 
    }
    
    public void setUseQLearning(boolean useQLearning) { 
        this.useQLearning = useQLearning; 
    }
    
    public void setQPriorWeight(double weight) {
        this.qPriorWeight = weight;
    }

    // Get Q-table statistics
    public void printQTableStats() {
        if (qTable.isEmpty()) {
            System.out.println("Q-table is empty");
            return;
        }
        
        double avgQ = qTable.values().stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double maxQ = qTable.values().stream().mapToDouble(Double::doubleValue).max().orElse(0.0);
        double minQ = qTable.values().stream().mapToDouble(Double::doubleValue).min().orElse(0.0);
        double stdDev = Math.sqrt(qTable.values().stream()
                .mapToDouble(q -> Math.pow(q - avgQ, 2))
                .average().orElse(0.0));
        
        System.out.printf("Q-table stats:\n");
        System.out.printf("  Entries: %d\n", qTable.size());
        System.out.printf("  Avg Q: %.3f ± %.3f\n", avgQ, stdDev);
        System.out.printf("  Range: [%.3f, %.3f]\n", minQ, maxQ);
        System.out.printf("  Games played: %d\n", gamesPlayed);
        System.out.printf("  Win rate: %.2f%%\n", gamesPlayed > 0 ? 100.0 * gamesWon / gamesPlayed : 0.0);
    }

    // Check with Neller
		public boolean isUniqueAristocratCard(SPState state, SPCard card) {
			// TODO Auto-generated method stub
			return state.playerAristocrats.get(state.playerTurn).stream().distinct() != null;
		}

    private double roundAwareHeuristicEval(SPState state) {
	    int round = state.round;
	    boolean isEndGame = state.isGameOver();
	    int player = state.playerTurn;

	    double totalScore = 0.0;
	    int cardCount = 0;

	    ArrayList<SPCard> allOwnedCards = new ArrayList<>();
	    allOwnedCards.addAll(state.playerWorkers.get(player));
	    allOwnedCards.addAll(state.playerBuildings.get(player));
	    allOwnedCards.addAll(state.playerAristocrats.get(player));

	    for (SPCard card : allOwnedCards) {
	        String type = card.type.toLowerCase();
	        double cardScore = 0.0;

	        // Always value workers, less in end game
	        if (type.equals("worker")) {
	            cardScore = 1.0 / (1 + card.cost);
	            if (isEndGame) cardScore *= 0.8;
	        }

	        // Mid game heuristic
	        if (!isEndGame && round > 3) {
	            if (type.equals("aristocrat") || type.equals("trading")) {
	                cardScore = card.rubles * 0.4 + card.points;
	            }
	        }

	        // End game: prioritize aristocrats, trading, points
	        if (isEndGame) {
	            if (type.equals("aristocrat") && isUniqueAristocratCard(state, card)) {
	                cardScore = 5.0 + card.points;
	            } else if (type.equals("aristocrat") || type.equals("trading")) {
	                cardScore = card.points + card.rubles * 0.5;
	            } else {
	                cardScore = card.points;
	            }
	        }

	        // Early game
	        if (round <= 3 && (type.equals("worker") || type.equals("building"))) {
	            cardScore = 1.0 / (1 + card.cost);
	        }

            // // Buy out hand at the last game round
            // if (isEndGame && state.playerHands.get(player).contains(card)) {
            //     cardScore += 2; // bonus for hand cards in end game
            // }

            if(isEndGame)
            {
                int handSize = state.playerHands.get(player).size();
                totalScore -= handSize * 0.3;
            }

	        totalScore += cardScore;
	        cardCount++;
	    }

	    if (cardCount > 0) {
	        totalScore /= cardCount; // normalize
	    }

	    return totalScore;
	}

    public static void main(String[] args) {
        MaiNeQ player = new MaiNeQ();
        player.setUseQLearning(true);
        
        // Training loop example:
        // for (int game = 0; game < numGames; game++) {
        //     player.startNewGame();
        //     SPState state = new SPState();
        //     
        //     while (!state.isGameOver()) {
        //         int action = player.getAction(state);
        //         state = state.getLegalActions().get(action).take();
        //     }
        //     
        //     boolean won = state.isWinner[0]; // Assuming player 0
        //     player.gameCompleted(won, 0);
        //     
        //     if (game % 100 == 0) {
        //         player.saveQTable("qtable_checkpoint.bin");
        //     }
        // }
        
        // Load/save Q-values
        player.loadQTable("MaiNeqtable_checkpoint_3500.bin");
        //player.printQTableStats();
        player.saveQTable("MaiNeqtable.bin");
    }
}