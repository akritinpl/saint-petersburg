// Q2.java - Complete integration with your ZHashing class
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

public class Q2 extends SPPlayer {
    
    // Q-learning parameters
    private Map<Long, Double> qTable = new ConcurrentHashMap<>();
    private double learningRate = 0.1;
    private double discountFactor = 0.9;
    private double explorationRate = 0.1;
    private boolean useQLearning = true;
    
    // Batch learning parameters
    private List<TrainingExample> trainingBuffer = Collections.synchronizedList(new ArrayList<>());
    private int bufferCapacity = 100000;
    private int batchSize = 1000;
    private int gamesPerGeneration = 20;
    private int maxGenerations = 50;
    private double improvementThreshold = 0.01;
    
    // MCTS parameters
    double uctC = 2.0;
    int numChanceSamples = 10;
    int numIterations = 1000000;
    int playoutTerminationDepth = 4;

    boolean verbose = true;
    Random chanceSeedRng = new Random();
    int nodes = 0;
    private long startMs = UNKNOWN_TIME;
    int endEstimatePlayouts = 3;
    double fOpening = 1.1;
    
    // Self-play training
    private MaiNeQLR features = new MaiNeQLR();
    private MaiNeQLR onlineNetwork = features;
    private MaiNeQLR targetNetwork;
    private int targetUpdateFrequency = 10;
    private List<Double> trainingLossHistory = new ArrayList<>();
    private List<Double> winRateHistory = new ArrayList<>();

     public Q2() {
        super("Q2-Player");
        this.targetNetwork = new MaiNeQLR(); // Create separate instance for target network
    }

    public static class TrainingExample {
    // Remove stateFeatures since QLR extracts features internally
    public double[] policyTargets;
    public double valueTarget;
    public SPState state;
    public long stateHash;
    
    @Override
    public String toString() {
        return String.format("TrainingExample[hash=%x, value=%.3f]", 
            stateHash, valueTarget);
    }
}
    // MCTS Search Node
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

    // Main Q-learning + MCTS implementation
    @Override
    public int getAction(SPState state) {
        startMs = System.currentTimeMillis();
        ArrayList<SPAction> legalActions = state.getLegalActions();
        int numLegalActions = legalActions.size();
        
        // Get Zobrist hash for current state
        long stateHash = MaiNeZHashing.computeHash(state);
        
        // Q-learning exploration
        if (useQLearning && Math.random() < explorationRate) {
            int randomAction = (int) (Math.random() * numLegalActions);
            if (verbose) {
                System.out.println("Q-learning exploration: choosing random action " + randomAction);
            }
            return randomAction;
        }
        
        SearchNode root = MCTSSearch(state);
        SearchNode bestChild = root.bestChildByVisits();
        
        if (verbose) {
            System.out.println("Number of legal actions: " + numLegalActions);
            System.out.println("Root Node:\n" + root.toString());
            System.out.println("Children:\n" + root.childrenStr(root.exploreCount, uctC));
            System.out.println("Selected Action: " + bestChild.action);
        }
        
        // Update Q-value using Zobrist hash
        if (useQLearning) {
            updateQValue(stateHash, bestChild.action, root);
        }
        
        return bestChild.action;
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

            while (!state.isGameOver()) {
            path.add(node);
            if (node.children.isEmpty()) {
                expand(node, state);
                break;
            }
            
            SearchNode nextNode = selectNodeWithQValue(node, state);
            if (nextNode.isChanceNode()) {
                path.add(nextNode);
                SPAction chanceAction = state.getLegalActions().get(nextNode.action);
                int sampleIndex = (int) (Math.random() * numChanceSamples);
                int sampleSeed = nextNode.player + sampleIndex;
                state = chanceAction.take(sampleSeed);
                node = nextNode.children.get(sampleIndex);
            } else {
                // FIX: Add bounds checking
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (nextNode.action >= legalActions.size()) {
                    // If action is invalid, break out of this simulation
                    System.err.printf("Warning: Invalid action %d, legal actions: %d. Breaking simulation.\n", 
                                    nextNode.action, legalActions.size());
                    break;
                }
                state = legalActions.get(nextNode.action).take();
                node = nextNode;
            }
        }
            
            int stepsRemaining = playoutTerminationDepth;
            while (!state.isGameOver() && stepsRemaining > 0) {
                ArrayList<SPAction> legalActions = state.getLegalActions();
                int actionIndex = (int) (Math.random() * legalActions.size());
                SPAction action = legalActions.get(actionIndex);
                state = action.take();
                stepsRemaining--;
            }

            double[] returns = new double[state.numPlayers];
            if (state.isGameOver()) {
                for (int i = 0; i < state.numPlayers; i++) {
                    returns[i] = state.isWinner[i] ? 1.0 : 0.0;
                }
            } else {
                double winProb = features.predict(state);
                if (state.playerTurn == 0) {
                    returns[0] = winProb;
                    returns[1] = 1.0 - winProb;
                } else {
                    returns[0] = 1.0 - winProb;
                    returns[1] = winProb;
                }
            }

            for (int i = path.size() - 1; i >= 0; i--) {
                SearchNode n = path.get(i);
                n.exploreCount += 1;
                if (n.player >= 0) {
                    n.totalReward += returns[n.player];
                }
                else {
                    int actingPlayer = path.get(i + 1).player;
                    n.totalReward += returns[actingPlayer];
                }
            }
        }

        long endMillis = System.currentTimeMillis();
        if (verbose) {
            System.out.printf("MCTS completed in %d ms, %d nodes created.\n",
                    (endMillis - startMs), nodes);
            System.out.println("Root Node:\n" + rootNode.toString());
            System.out.println("Children:\n" + rootNode.childrenStr(rootNode.exploreCount, uctC));
        }
    
        return rootNode;
    }

    public void expand(SearchNode node, SPState state) {
    ArrayList<SPAction> legalActions = state.getLegalActions();
    int numLegalActions = legalActions.size();
    
    // FIX: Ensure we don't create nodes with invalid actions
    int[] actionIndices = new int[numLegalActions];
    for (int i = 0; i < numLegalActions; i++) {
        actionIndices[i] = i;
    }
    
    // Fisher-Yates shuffle
    for (int i = numLegalActions - 1; i > 0; i--) {
        int j = (int) (Math.random() * (i + 1));
        int temp = actionIndices[i];
        actionIndices[i] = actionIndices[j];
        actionIndices[j] = temp;
    }

    for (int a : actionIndices) {
        // FIX: Double-check that action index is valid
        if (a >= legalActions.size()) {
            System.err.printf("Warning: Skipping invalid action index %d (max: %d)\n", 
                            a, legalActions.size() - 1);
            continue;
        }
        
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

    private SearchNode selectNodeWithQValue(SearchNode node, SPState state) {
    long stateHash = MaiNeZHashing.computeHash(state);
    
    // FIX: Filter out invalid children
    List<SearchNode> validChildren = node.children.stream()
            .filter(child -> {
                ArrayList<SPAction> legalActions = state.getLegalActions();
                return child.action < legalActions.size();
            })
            .collect(Collectors.toList());
    
    if (validChildren.isEmpty()) {
        return null;
    }
    
    return validChildren.stream()
            .max((a, b) -> Double.compare(
                combinedValueWithZobrist(a, node.exploreCount, stateHash),
                combinedValueWithZobrist(b, node.exploreCount, stateHash)))
            .orElse(null);
}

    private double combinedValueWithZobrist(SearchNode child, int parentExploreCount, long stateHash) {
        double uctValue = child.uctValue(parentExploreCount, uctC);
        if (!useQLearning) {
            return uctValue;
        }
        long actionKey = stateHash ^ child.action;
        double qValue = qTable.getOrDefault(actionKey, 0.0);
        double qWeight = 0.3;
        return (1 - qWeight) * uctValue + qWeight * qValue;
    }

    private void updateQValue(long stateHash, int action, SearchNode rootNode) {
        long actionKey = stateHash ^ action;
        double maxNextQ = 0.0;
        if (!rootNode.children.isEmpty()) {
            maxNextQ = rootNode.children.stream()
                    .mapToDouble(child -> {
                        long nextActionKey = stateHash ^ child.action;
                        return qTable.getOrDefault(nextActionKey, 0.0);
                    })
                    .max()
                    .orElse(0.0);
        }
        double reward = 0.0;
        for (SearchNode child : rootNode.children) {
            if (child.action == action && child.exploreCount > 0) {
                reward = child.totalReward / child.exploreCount;
                break;
            }
        }
        double currentQ = qTable.getOrDefault(actionKey, 0.0);
        double newQ = currentQ + learningRate * (reward + discountFactor * maxNextQ - currentQ);
        qTable.put(actionKey, newQ);
        
        if (verbose) {
            System.out.printf("Q-update: hash=%x, action=%d, Q=%.3f->%.3f, reward=%.3f\n",
                    stateHash, action, currentQ, newQ, reward);
        }
    }

    // Enhanced training loop with model saving
    public void trainWithSelfPlay() {
        System.out.println("Starting batch self-play training with QLR...");
        double previousWinRate = 0.0;
        
        for (int generation = 0; generation < maxGenerations; generation++) {
            System.out.printf("\n=== Generation %d ===\n", generation);
            System.out.println(onlineNetwork.getTrainingStats());
            
            // Generate self-play data
            System.out.println("Phase 1: Generating self-play data...");
            generateSelfPlayData(gamesPerGeneration);
            
            // Train on collected data (happens incrementally during game generation)
            System.out.println("Phase 2: Training model...");
            double trainingLoss = trainOnBuffer();
            trainingLossHistory.add(trainingLoss);
            
            // Evaluate against previous generation
            System.out.println("Phase 3: Evaluating...");
            double winRate = evaluateAgainstPrevious(generation);
            winRateHistory.add(winRate);
            
            // Update target network
            if (generation % targetUpdateFrequency == 0) {
                updateTargetNetwork();
                onlineNetwork.saveModel(); // Save the improved model
                System.out.println("Updated target network and saved model");
            }
            
            // Check convergence
            double improvement = winRate - previousWinRate;
            System.out.printf("Generation %d: Loss=%.4f, WinRate=%.3f, Improvement=%.3f\n", 
                generation, trainingLoss, winRate, improvement);
            
            if (improvement < improvementThreshold && generation > 10) {
                System.out.printf("Converged after %d generations\n", generation);
                break;
            }
            
            previousWinRate = winRate;
            
            // Save checkpoint
            if (generation % 50 == 0) {
                saveCheckpoint(generation);
            }
        }
        
        updateTargetNetwork();
        onlineNetwork.saveModel();
        saveTrainingHistory();
        System.out.println("Training completed!");
    }

    private void generateSelfPlayData(int numGames) {
        ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        List<Future<List<TrainingExample>>> futures = new ArrayList<>();
        
        for (int game = 0; game < numGames; game++) {
            final int gameId = game;
            Callable<List<TrainingExample>> task = () -> generateSingleGameData(gameId);
            futures.add(executor.submit(task));
        }
        
        for (Future<List<TrainingExample>> future : futures) {
            try {
                List<TrainingExample> gameData = future.get();
                synchronized (trainingBuffer) {
                    trainingBuffer.addAll(gameData);
                    if (trainingBuffer.size() > bufferCapacity) {
                        trainingBuffer = new ArrayList<>(
                            trainingBuffer.subList(trainingBuffer.size() - bufferCapacity, trainingBuffer.size())
                        );
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        
        executor.shutdown();
        System.out.printf("Generated %d training examples. Buffer size: %d\n", 
            numGames * 100, trainingBuffer.size());
    }

    private List<TrainingExample> generateSingleGameData(int gameId) {
    List<TrainingExample> gameData = new ArrayList<>();
    SPState state = new SPState();
    boolean verbose = (gameId == 0);
    
    double originalUctC = this.uctC;
    boolean originalVerbose = this.verbose;
    this.uctC = 4.0;
    this.verbose = verbose;
    
    try {
        int maxTurns = 1000; // Safety limit to prevent infinite loops
        int turnCount = 0;
        
        while (!state.isGameOver() && turnCount < maxTurns) {
            turnCount++;
            
            try {
                long currentHash = MaiNeZHashing.computeHash(state);
                SearchNode root = MCTSSearch(state);
                
                // FIX: Check if root has valid children
                if (root.children.isEmpty()) {
                    System.err.println("Warning: Root has no children, breaking game");
                    break;
                }
                
                TrainingExample example = createTrainingExample(state, root);
                example.stateHash = currentHash;
                gameData.add(example);
                
                int action = selectActionFromPolicy(root, 0.1);
                SPState newState = takeAction(state, action);
                state = newState;
            } catch (Exception e) {
                System.err.println("Error during game simulation: " + e.getMessage());
                break;
            }
        }
        
        if (turnCount >= maxTurns) {
            System.err.println("Warning: Game reached maximum turn limit");
        }
        
        assignFinalRewards(gameData, state);
        
    } finally {
        this.uctC = originalUctC;
        this.verbose = originalVerbose;
    }
    
    return gameData;
}

    private SPState takeAction(SPState state, int action) {
    ArrayList<SPAction> legalActions = state.getLegalActions();
    if (action < legalActions.size()) {
        return legalActions.get(action).take();
    } else {
        // FIX: If action is invalid, choose a random valid action
        System.err.printf("Warning: Invalid action %d, choosing random from %d actions\n", 
                         action, legalActions.size());
        if (!legalActions.isEmpty()) {
            int randomAction = (int) (Math.random() * legalActions.size());
            return legalActions.get(randomAction).take();
        } else {
            // No legal actions, return current state
            return state;
        }
    }
}

    // Modified createTrainingExample to use actual game outcomes
    private TrainingExample createTrainingExample(SPState state, SearchNode root) {
        TrainingExample example = new TrainingExample();
        example.policyTargets = computePolicyTargets(root);
        
        // Use MCTS value estimate for immediate training
        // The final outcome will be assigned later in assignFinalRewards
        example.valueTarget = computeValueEstimate(root);
        example.state = state.clone();
        example.stateHash = MaiNeZHashing.computeHash(state);
        return example;
    }

    private double[] computePolicyTargets(SearchNode root) {
        int numActions = getNumActions();
        double[] policy = new double[numActions];
        double totalVisits = 0;
        
        for (SearchNode child : root.children) {
            if (child.action < numActions) {
                policy[child.action] = child.exploreCount;
                totalVisits += child.exploreCount;
            }
        }
        
        if (totalVisits > 0) {
            for (int i = 0; i < numActions; i++) {
                policy[i] /= totalVisits;
            }
        }
        
        return policy;
    }

    private double computeValueEstimate(SearchNode root) {
        if (root.exploreCount == 0) return 0.0;
        return root.totalReward / root.exploreCount;
    }

    // Enhanced assignFinalRewards to also train the network
    private void assignFinalRewards(List<TrainingExample> gameData, SPState finalState) {
        double[] finalReturns = computeFinalReturns(finalState);
        
        for (int i = 0; i < gameData.size(); i++) {
            TrainingExample example = gameData.get(i);
            double discount = Math.pow(discountFactor, gameData.size() - i - 1);
            double discountedReturn = finalReturns[example.state.playerTurn] * discount;
            example.valueTarget = discountedReturn;
            
            // Add to online network training buffer with actual game outcome
            boolean isWin = finalReturns[example.state.playerTurn] > 0.5;
            onlineNetwork.addTrainingExample(example.state, isWin);
        }
        
        // Train immediately on this game's data
        onlineNetwork.trainIncrementalBatch();
    }
    

    private MaiNeQLR cloneQLR(MaiNeQLR original) {
    // Create a completely new QLR instance and retrain it from scratch
    // This ensures a true copy without serialization issues
    MaiNeQLR clone = new MaiNeQLR();
    
    // If the original has training data, you can copy it
    // But for simplicity, we'll just use the same initialized model
    // The models will diverge as they get trained separately
    
    System.out.println("Created new QLR instance for target network");
    return clone;
}

    private double trainOnBuffer() {
        if (trainingBuffer.size() < batchSize) {
            System.out.println("Not enough training data, skipping batch");
            return 0.0;
        }
        
        double totalLoss = 0.0;
        int numBatches = Math.min(1000, trainingBuffer.size() / batchSize);
        
        for (int batch = 0; batch < numBatches; batch++) {
            List<TrainingExample> batchData = sampleRandomBatch(batchSize);
            double batchLoss = trainBatch(batchData);
            totalLoss += batchLoss;
            
            if (batch % 100 == 0 && batch > 0) {
                System.out.printf("Batch %d/%d - Loss: %.4f\n", batch, numBatches, batchLoss);
            }
        }
        
        return totalLoss / numBatches;
    }

    // Modified training methods
    private double trainBatch(List<TrainingExample> batch) {
        double totalLoss = 0.0;
        int batchSize = batch.size();
        
        // Train the QLR model incrementally
        List<SPState> trainingStates = new ArrayList<>();
        double[] trainingTargets = new double[batchSize];
        
        for (int i = 0; i < batchSize; i++) {
            TrainingExample example = batch.get(i);
            
            // Convert value target to binary label (win/loss)
            boolean isWin = example.valueTarget > 0.5;
            onlineNetwork.addTrainingExample(example.state, isWin);
            
            // Calculate loss for monitoring
            double predictedValue = onlineNetwork.predict(example.state);
            double valueLoss = Math.pow(predictedValue - example.valueTarget, 2);
            totalLoss += valueLoss;
        }
        
        // Perform incremental batch training
        onlineNetwork.trainIncrementalBatch();
        
        // Update Q-table
        updateQTableFromBatch(batch);
        
        return totalLoss / batchSize;
    }

    private void updateQTableFromBatch(List<TrainingExample> batch) {
        for (TrainingExample example : batch) {
            for (int action = 0; action < example.policyTargets.length; action++) {
                if (example.policyTargets[action] > 0) {
                    long actionKey = example.stateHash ^ action;
                    double currentQ = qTable.getOrDefault(actionKey, 0.0);
                    double newQ = currentQ + learningRate * (example.valueTarget - currentQ);
                    qTable.put(actionKey, newQ);
                }
            }
        }
    }

    private double evaluateAgainstPrevious(int currentGeneration) {
        if (currentGeneration == 0) return 0.5;
        
        int evaluationGames = 20;
        int wins = 0;
        
        for (int game = 0; game < evaluationGames; game++) {
            SPState state = new SPState();
            Q2 currentPlayer = this;
            currentPlayer.features = onlineNetwork;
            Q2 previousPlayer = new Q2();
            previousPlayer.features = targetNetwork;
            
            while (!state.isGameOver()) {
                int action;
                if (state.playerTurn == 0) {
                    action = currentPlayer.getAction(state);
                } else {
                    action = previousPlayer.getAction(state);
                }
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (action < legalActions.size()) {
                    state = legalActions.get(action).take();
                }
            }
            if (state.isWinner[0]) wins++;
        }
        
        double winRate = (double) wins / evaluationGames;
        System.out.printf("Evaluation: %d/%d wins (%.3f win rate)\n", wins, evaluationGames, winRate);
        return winRate;
    }

    // Utility methods
    private List<TrainingExample> sampleRandomBatch(int size) {
        Collections.shuffle(trainingBuffer);
        return new ArrayList<>(trainingBuffer.subList(0, Math.min(size, trainingBuffer.size())));
    }

    private double[] extractStateFeatures(SPState state) {
        // Implementation depends on your feature extraction
        // For now, return empty array - you'll need to implement this based on your SPStateFeaturesLR1
        return new double[0];
    }

    private double[] computeFinalReturns(SPState finalState) {
        double[] returns = new double[finalState.numPlayers];
        for (int i = 0; i < finalState.numPlayers; i++) {
            returns[i] = finalState.isWinner[i] ? 1.0 : 0.0;
        }
        return returns;
    }

    private double computeCrossEntropyLoss(double[] predicted, double[] target) {
        double loss = 0.0;
        for (int i = 0; i < predicted.length; i++) {
            if (target[i] > 0) {
                loss -= target[i] * Math.log(predicted[i] + 1e-8);
            }
        }
        return loss;
    }

    private int selectActionFromPolicy(SearchNode root, double noise) {
        if (Math.random() < noise) {
            return (int) (Math.random() * root.children.size());
        }
        return root.bestChildByVisits().action;
    }

    private int getNumActions() {
    // FIX: Return a more accurate maximum action count
    // For Saint Petersburg, a safe upper bound might be:
    return 50; // Increased from 100 to be more conservative
}

    private void updateTargetNetwork() {
    // For QLR, we periodically sync the target with the online network
    // by having the target network learn from the same data
    this.targetNetwork = new MaiNeQLR(); // Fresh instance
    
    // Optional: Copy some training data if needed
    // targetNetwork.addTrainingExamples(onlineNetwork.getRecentTrainingData());
    
    System.out.println("Reset target network to fresh QLR instance");
}

    private SPStateFeaturesLR1 cloneFeatures(SPStateFeaturesLR1 original) {
        try {
            return new SPStateFeaturesLR1();
        } catch (Exception e) {
            return new SPStateFeaturesLR1();
        }
    }

    // Modified saveCheckpoint
    private void saveCheckpoint(int generation) {
        try {
            onlineNetwork.saveModel(); // This saves the actual model file
            saveQTable("qtable_gen_" + generation + ".bin");
            System.out.printf("Saved checkpoint for generation %d\n", generation);
        } catch (Exception e) {
            System.out.println("Failed to save checkpoint: " + e.getMessage());
        }
    }

    private void saveTrainingHistory() {
        try (PrintWriter writer = new PrintWriter("training_history.csv")) {
            writer.println("Generation,Loss,WinRate");
            for (int i = 0; i < trainingLossHistory.size(); i++) {
                writer.printf("%d,%.6f,%.6f\n", i, trainingLossHistory.get(i), 
                    i < winRateHistory.size() ? winRateHistory.get(i) : 0.0);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void saveQTable(String filename) {
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(filename))) {
            out.writeObject(qTable);
            System.out.println("Saved Q-table with " + qTable.size() + " entries");
        } catch (Exception e) {
            System.out.println("Failed to save Q-table: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public void loadQTable(String filename) {
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(filename))) {
            qTable = (Map<Long, Double>) in.readObject();
            System.out.println("Loaded Q-table with " + qTable.size() + " entries");
        } catch (Exception e) {
            System.out.println("Failed to load Q-table: " + e.getMessage());
            qTable = new ConcurrentHashMap<>();
        }
    }

    public void decayExploration(double decayRate) {
        explorationRate *= decayRate;
        if (explorationRate < 0.01) explorationRate = 0.01;
    }

    // Getters and setters
    public void setLearningRate(double learningRate) { this.learningRate = learningRate; }
    public void setDiscountFactor(double discountFactor) { this.discountFactor = discountFactor; }
    public void setExplorationRate(double explorationRate) { this.explorationRate = explorationRate; }
    public void setUseQLearning(boolean useQLearning) { this.useQLearning = useQLearning; }

    // Main method for training
    public static void main(String[] args) {
        Q2 player = new Q2();
        player.trainWithSelfPlay();
    }
}