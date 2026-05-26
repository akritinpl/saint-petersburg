import java.util.ArrayList;

public class MaiNeQTrainer {

    public static void trainWithSelfPlay(MaiNeQ player, int numGames) {
        System.out.println("Starting self-play training for " + numGames + " games...");
        
        for (int game = 0; game < numGames; game++) {
            SPState state = new SPState();
            MaiNeQ opponent = new MaiNeQ(); // Fresh opponent for each game
            
            // Set opponent to use Q-learning but with lower exploration
            opponent.setUseQLearning(true);
            opponent.setExplorationRate(0.05); // Less exploration for opponent
            
            int turnCount = 0;
            int maxTurns = 500;
            
            while (!state.isGameOver() && turnCount < maxTurns) {
                turnCount++;
                
                int action;
                if (state.playerTurn == 0) {
                    action = player.getAction(state); // Main player
                } else {
                    action = opponent.getAction(state); // Opponent
                }
                
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (action < legalActions.size()) {
                    state = legalActions.get(action).take();
                } else {
                    break; // Safety
                }
            }
            
            // Print progress
            if ((game + 1) % 100 == 0) {
                System.out.printf("Completed %d/%d games. ", game + 1, numGames);
                player.printQTableStats();
                
                // Gradually reduce exploration
                player.decayExploration(0.995);
            }
        }
        
        System.out.println("Training completed!");
        player.saveQTable("trained_qtable.bin");
    }

    public static void trainAgainstRandom(MaiNeQ player, int numGames) {
        System.out.println("Training against random players for " + numGames + " games...");
        int wins = 0;
        
        for (int game = 0; game < numGames; game++) {
            SPState state = new SPState();
            SPRandomPlayer randomPlayer = new SPRandomPlayer();
            
            int turnCount = 0;
            int maxTurns = 500;
            
            while (!state.isGameOver() && turnCount < maxTurns) {
                turnCount++;
                
                int action;
                if (state.playerTurn == 0) {
                    action = player.getAction(state); // Q player
                } else {
                    action = randomPlayer.getAction(state); // Random opponent
                }
                
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (action < legalActions.size()) {
                    state = legalActions.get(action).take();
                } else {
                    break;
                }
            }
            
            // Check if Q player won
            if (state.isWinner[0]) {
                wins++;
            }
            
            // Print progress
            if ((game + 1) % 100 == 0) {
                double winRate = (double) wins / (game + 1);
                System.out.printf("Game %d/%d - Win rate: %.2f. ", game + 1, numGames, winRate);
                player.printQTableStats();
                
                // Reduce exploration over time
                player.decayExploration(0.99);
            }
        }
        
        System.out.printf("Final win rate against random: %.2f\n", (double) wins / numGames);
        player.saveQTable("qtable_vs_random.bin");
    }

    public static void trainIterative(MaiNeQ player, int generations, int gamesPerGen) {
        System.out.println("Starting iterative training for " + generations + " generations...");
        
        MaiNeQ bestPlayer = new MaiNeQ();
        double bestWinRate = 0.0;
        
        for (int gen = 0; gen < generations; gen++) {
            System.out.printf("\n=== Generation %d ===\n", gen);
            
            // Train current generation
            trainWithSelfPlay(player, gamesPerGen);
            
            // Evaluate against previous best
            double winRate = evaluateAgainst(player, bestPlayer, 50);
            System.out.printf("Win rate against previous best: %.2f\n", winRate);
            
            // If better, update best player
            if (winRate > bestWinRate) {
                bestWinRate = winRate;
                bestPlayer = clonePlayer(player);
                System.out.println("New best player found!");
            }
            
            // Save checkpoint
            player.saveQTable("checkpoint_gen_" + gen + ".bin");
            
            // Reduce exploration
            player.decayExploration(0.95);
            
            System.out.printf("Generation %d completed. Best win rate: %.2f\n", gen, bestWinRate);
        }
        
        // Save the best player
        bestPlayer.saveQTable("best_qplayer.bin");
    }
    
    private static double evaluateAgainst(MaiNeQ player1, MaiNeQ player2, int numGames) {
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
    
    private static MaiNeQ clonePlayer(MaiNeQ original) {
        MaiNeQ clone = new MaiNeQ();
        // Copy Q-table
        clone.loadQTable("temp_clone.bin");
        original.saveQTable("temp_clone.bin");
        return clone;
    }


     public static void main(String[] args) {
        MaiNeQ player = new MaiNeQ();
        player.setUseQLearning(true);
        player.setExplorationRate(0.2);
        
        // Just play 100 games against random opponents
        for (int i = 0; i < 550; i++) {

            // Print what game i started
            System.out.println("Starting game " + i);
            SPState state = new SPState();
            // SPRandomPlayer random = new SPRandomPlayer();

            SPMCTSPlayer MCTSPlayer = new SPMCTSPlayer();
            
            while (!state.isGameOver()) {
                int action = (state.playerTurn == 0) ? 
                    player.getAction(state) : MCTSPlayer.getAction(state);
                
                ArrayList<SPAction> legalActions = state.getLegalActions();
                if (action < legalActions.size()) {
                    state = legalActions.get(action).take();
                }
            }
            
            
                System.out.println("Completed " + (i) + " games");
            
        }
        
        player.saveQTable("simple_trained.bin");
        System.out.println("Training completed!");
    }
}
