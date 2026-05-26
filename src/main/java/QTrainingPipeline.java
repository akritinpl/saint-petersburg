
import java.util.ArrayList;

public class QTrainingPipeline {
    
    public static void main(String[] args) {
        MaiNeQ player = new MaiNeQ();
        
        // Configure Q-learning parameters
        player.setUseQLearning(true);
        player.setLearningRate(0.1);
        player.setDiscountFactor(0.9);
        player.setExplorationRate(0.3);
        
        // Phase 1: Train against random players (fast learning)
        System.out.println("=== PHASE 1: Training against random players ===");
        MaiNeQTrainer.trainAgainstRandom(player, 500);
        
        // Phase 2: Self-play (refinement)
        System.out.println("\n=== PHASE 2: Self-play refinement ===");
        MaiNeQTrainer.trainWithSelfPlay(player, 500);
        
        // Phase 3: Iterative improvement
        System.out.println("\n=== PHASE 3: Iterative improvement ===");
        MaiNeQTrainer.trainIterative(player, 10, 100);
        
        // Final evaluation
        System.out.println("\n=== FINAL EVALUATION ===");
        evaluateFinalPlayer(player);
    }
    
    public static void evaluateFinalPlayer(MaiNeQ player) {
        // Test against random
        SPRandomPlayer random = new SPRandomPlayer();
        double winRateVsRandom = evaluateMatchup(player, random, 100);
        System.out.printf("Win rate vs random: %.2f\n", winRateVsRandom);
        
        // Test against MCTS without Q-learning
        MaiNeQ mctsOnly = new MaiNeQ();
        mctsOnly.setUseQLearning(false);
        double winRateVsMCTS = evaluateMatchup(player, mctsOnly, 50);
        System.out.printf("Win rate vs MCTS-only: %.2f\n", winRateVsMCTS);
        
        // Save final model
        player.saveQTable("final_trained_qplayer.bin");
        player.printQTableStats();
    }
    
    private static double evaluateMatchup(SPPlayer player1, SPPlayer player2, int numGames) {
        int wins = 0;
        
        for (int game = 0; game < numGames; game++) {
            SPState state = new SPState();
            
            int turnCount = 0;
            int maxTurns = 500;
            
            while (!state.isGameOver() && turnCount < maxTurns) {
                turnCount++;
                
                int action;
                if (state.playerTurn == 0) {
                    action = player1.getAction(state);
                } else {
                    action = player2.getAction(state);
                }
                
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (action < legalActions.size()) {
                    state = legalActions.get(action).take();
                } else {
                    break;
                }
            }
            
            if (state.isWinner[0]) {
                wins++;
            }
        }
        
        return (double) wins / numGames;
    }
}