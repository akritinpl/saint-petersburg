import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.factory.Nd4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AlphaZeroTrainer {
    private SPNetwork network;
    private GameEncoder encoder;
    private SPSimulateGame simulator;
    private int replayBufferSize;
    private List<TrainingExample> replayBuffer;

    public AlphaZeroTrainer(SPNetwork network, GameEncoder encoder, 
                           SPSimulateGame simulator, int replayBufferSize) {
        this.network = network;
        this.encoder = encoder;
        this.simulator = simulator;
        this.replayBufferSize = replayBufferSize;
        this.replayBuffer = new ArrayList<>();
    }

    public void train(int iterations, int gamesPerIteration, int batchSize, int epochs) {
        for (int iter = 0; iter < iterations; iter++) {
            System.out.println("\n=== Iteration " + (iter + 1) + "/" + iterations + " ===");
            
            // Self-play games
            for (int game = 0; game < gamesPerIteration; game++) {
                System.out.println("Playing game " + (game + 1) + "/" + gamesPerIteration);
                List<TrainingExample> examples = selfPlayGame();
                replayBuffer.addAll(examples);
                
                // Keep buffer size manageable
                if (replayBuffer.size() > replayBufferSize) {
                    replayBuffer = replayBuffer.subList(
                        replayBuffer.size() - replayBufferSize, 
                        replayBuffer.size()
                    );
                }
            }
            
            System.out.println("Replay buffer size: " + replayBuffer.size());
            
            // Train network
            if (replayBuffer.size() >= batchSize) {
                System.out.println("Training network...");
                trainNetwork(batchSize, epochs);
            }
        }
    }

    private List<TrainingExample> selfPlayGame() {
        List<TrainingExample> examples = new ArrayList<>();
        SPState state = new SPState(2); // 2 players
        
        // Use FixedAlphaZeroPlayer instead
        FixedAlphaZeroPlayer player = new FixedAlphaZeroPlayer(
            network, encoder, 50, 1.5, 1.0  // Higher temperature for exploration
        );

        int moveCount = 0;
        while (!state.isGameOver() && moveCount < 200) {
            List<SPAction> legalActions = state.getLegalActions();
            if (legalActions.isEmpty()) break;
            
            // Get action with policy from MCTS
            FixedAlphaZeroPlayer.ActionResult result = player.selectActionWithPolicy(state, legalActions);
            
            // Store training example
            INDArray stateVector = encoder.encodeState(state);
            INDArray policyVector = createPolicyVector(result.mctsPolicy, legalActions, state);
            
            examples.add(new TrainingExample(stateVector, policyVector, 0.0, state.playerTurn));
            
            // Take action - FixedAlphaZeroPlayer already handles matching
            SPAction actionToTake = result.action;
            
            // Additional safety: verify it's legal
            boolean isLegal = false;
            for (SPAction legal : legalActions) {
                if (legal.toString().equals(actionToTake.toString())) {
                    actionToTake = legal; // Use the actual legal action object
                    isLegal = true;
                    break;
                }
            }
            
            if (!isLegal) {
                System.err.println("Action not legal, using first legal action");
                actionToTake = legalActions.get(0);
            }
            
            state = actionToTake.take(state);
            moveCount++;
        }

        // Assign final rewards based on game outcome
        if (state.isGameOver()) {
            boolean[] winners = state.isWinner;
            if (winners == null) {
                winners = new boolean[state.numPlayers];
                int maxPoints = 0;
                for (int p = 0; p < state.numPlayers; p++) {
                    if (state.playerPoints[p] > maxPoints) {
                        maxPoints = state.playerPoints[p];
                    }
                }
                for (int p = 0; p < state.numPlayers; p++) {
                    winners[p] = state.playerPoints[p] == maxPoints;
                }
            }
            
            // Update rewards from perspective of each player
            for (TrainingExample ex : examples) {
                ex.value = winners[ex.playerIndex] ? 1.0 : -1.0;
            }
        }

        System.out.println("Game finished with " + examples.size() + " examples");
        return examples;
    }

    private INDArray createPolicyVector(List<MCTSNode.ActionProb> mctsPolicy, 
                                       List<SPAction> legalActions, SPState state) {
        double[] policy = new double[encoder.getActionSize()];
        
        for (MCTSNode.ActionProb ap : mctsPolicy) {
            int idx = encoder.encodeAction(ap.action, state);
            if (idx >= 0 && idx < policy.length) {
                policy[idx] = ap.probability;
            }
        }
        
        return Nd4j.create(policy).reshape(1, encoder.getActionSize());
    }

    private void trainNetwork(int batchSize, int epochs) {
        Collections.shuffle(replayBuffer);
        
        for (int epoch = 0; epoch < epochs; epoch++) {
            double totalPolicyLoss = 0.0;
            double totalValueLoss = 0.0;
            int batches = 0;
            
            for (int i = 0; i < replayBuffer.size(); i += batchSize) {
                int end = Math.min(i + batchSize, replayBuffer.size());
                List<TrainingExample> batch = replayBuffer.subList(i, end);
                
                // Prepare batch data
                List<INDArray> states = new ArrayList<>();
                List<INDArray> policies = new ArrayList<>();
                List<Double> values = new ArrayList<>();
                
                for (TrainingExample ex : batch) {
                    states.add(ex.state);
                    policies.add(ex.policy);
                    values.add(ex.value);
                }
                
                // Stack into batch tensors
                INDArray stateBatch = Nd4j.vstack(states.toArray(new INDArray[0]));
                INDArray policyBatch = Nd4j.vstack(policies.toArray(new INDArray[0]));
                INDArray valueBatch = Nd4j.create(
                    values.stream().mapToDouble(Double::doubleValue).toArray()
                ).reshape(values.size(), 1);
                
                // Train
                network.trainPolicy(stateBatch, policyBatch);
                network.trainValue(stateBatch, valueBatch);
                
                batches++;
            }
            
            if (epoch % 5 == 0) {
                System.out.println("  Epoch " + epoch + "/" + epochs + " complete");
            }
        }
    }

    private static class TrainingExample {
        INDArray state;
        INDArray policy;
        double value;
        int playerIndex;

        TrainingExample(INDArray state, INDArray policy, double value, int playerIndex) {
            this.state = state;
            this.policy = policy;
            this.value = value;
            this.playerIndex = playerIndex;
        }
    }
}