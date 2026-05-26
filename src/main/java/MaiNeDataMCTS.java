import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;

public class MaiNeDataMCTS {
    ArrayList<SPFeature> features;
    SPMCTSPlayer player1;
    SPMCTSPlayer player2;

    public MaiNeDataMCTS() {
        features = new ArrayList<>();
        features.add(new SPFeatureCurrentPhase());
        features.add(new SPFeatureCurrentRound());
        features.add(new SPCardsBoughtInPhase());
        features.add(new SPFeatureCardsOfferedBottom());
        
        player1 = new SPMCTSPlayer();
        player2 = new SPMCTSPlayer();
        player1.verbose = false;
        player2.verbose = false;

        //generate CSV play data
        boolean append = true; // Set to false to overwrite
        generateCSVData("MaiNe_MCTS_Data.csv", 10000, append);
    }

    public String getCSVHeader() {
        StringBuilder header = new StringBuilder();

        for (SPFeature feature : features) {
            header.append(feature.getName()).append(",");
        }

        header.append("q,");
        header.append("discard_pile,");
        header.append("is_winner");

        return header.toString();
    }

    public String getCSVRow(SPState state, SPAction action, double qVal, boolean isWinner) {
        int winnerVal = isWinner ? 1 : 0;
        StringBuilder row = new StringBuilder();
        
        // Update cards bought tracker before getting features
        if (action instanceof SPBuyAction) {
            SPCardsBoughtInPhase cardsBoughtFeature = (SPCardsBoughtInPhase) features.get(2);
            cardsBoughtFeature.updateWithAction(state, (SPBuyAction) action);
        }
        
        for (SPFeature feature : features) {
            Object value = feature.getValue(state);
            row.append(value).append(",");
        }
        
        row.append(String.format("%.3f", qVal)).append(",");
        row.append(getCardNames(state.discardPile)).append(",");
        row.append(winnerVal);
        
        return row.toString();
    }

    private String getCardNames(ArrayList<SPCard> cards) {
        if (cards.isEmpty()) {
            return "";
        }
        ArrayList<String> names = new ArrayList<>();
        for (SPCard card : cards) {
            names.add(card.name);
        }
        return String.join(";", names);
    }

    public void generateCSVData(String filename, int numGames, boolean append) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename, append))) {
            // Only write header if creating new file (not appending)
            if (!append) {
                writer.println(getCSVHeader());
            }
            long startTime = System.currentTimeMillis();
            
            for (int i = 0; i < numGames; i++) {
                playAndWriteGame(writer);
                
                if ((i + 1) % 10 == 0) {
                    System.out.printf("Completed %d games\n", i + 1);
                }
            }
            
            long endTime = System.currentTimeMillis();
            System.out.println("Generated " + numGames + " games in " + (endTime - startTime) / 1000.0 + " seconds.");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    
    public void playAndWriteGame(PrintWriter writer) {
        SPState state = new SPState(2);
        SPPlayer[] players = {player1, player2};
        
        ArrayList<SPState> gameStates = new ArrayList<>();
        ArrayList<SPAction> gameActions = new ArrayList<>();
        ArrayList<Double> gameQValues = new ArrayList<>();
        
        // Play the game and collect data
        while (!state.isGameOver()) {
            gameStates.add(state.clone());
            
            int currentPlayer = state.playerTurn;
            SPMCTSPlayer mctsPlayer = (SPMCTSPlayer) players[currentPlayer];
            
            // Run MCTS search to get the root node
            SPMCTSPlayer.SearchNode root = mctsPlayer.MCTSSearch(state);
            
            // Get the best action
            SPMCTSPlayer.SearchNode bestChild = root.bestChildByVisits();
            int actionIndex = bestChild.action;
            
            // Get Q value from the best child
            double qValue = bestChild.exploreCount > 0 ? 
                bestChild.totalReward / bestChild.exploreCount : 0.5;
            
            gameQValues.add(qValue);
            
            ArrayList<SPAction> legalActions = state.getLegalActions();
            SPAction action = legalActions.get(actionIndex);
            gameActions.add(action);
            
            state = action.take();
        }
        
        // Game is over, determine winners
        boolean[] isWinner = state.isWinner;
        
        // Write all rows for this game
        for (int i = 0; i < gameActions.size(); i++) {
            SPState gameState = gameStates.get(i);
            SPAction gameAction = gameActions.get(i);
            double qValue = gameQValues.get(i);
            boolean winner = isWinner[gameState.playerTurn];
            
            writer.println(getCSVRow(gameState, gameAction, qValue, winner));
        }
    }

    // current_phase - current phase number
    class SPFeatureCurrentPhase extends SPFeature {
        public SPFeatureCurrentPhase() {
            super("phase", "current phase number");
        }

        public Object getValue(SPState state) {
            return SPState.PHASE_NAMES.get(state.phase);
        }
    }

    // current_round - current round number
    class SPFeatureCurrentRound extends SPFeature {
        public SPFeatureCurrentRound() {
            super("current_round", "current round number");
        }

        public Object getValue(SPState state) {
            return state.round;
        }
    }

    // cards bought this phase and round
    class SPCardsBoughtInPhase extends SPFeature {
        private ArrayList<String> cardsBought = new ArrayList<>();
        private int lastRound = 1;
        private int lastPhase = SPState.WORKER;
        
        public SPCardsBoughtInPhase(){
            super("cards_bought_this_phase", "cards bought in phase in the current round");
        }
        
        public void updateWithAction(SPState state, SPBuyAction action) {
            // Check if phase or round changed, reset if so
            if (state.phase != lastPhase || state.round != lastRound) {
                cardsBought.clear();
                lastPhase = state.phase;
                lastRound = state.round;
            }
            
            // Track buy action
            cardsBought.add(action.card.name);
        }

        public Object getValue(SPState state) {
            // Check if phase or round changed, reset if so
            if (state.phase != lastPhase || state.round != lastRound) {
                cardsBought.clear();
                lastPhase = state.phase;
                lastRound = state.round;
            }
            
            return String.join(";", cardsBought);
        }
    }

    // cards_offered_bottom – number of cards offered on the bottom of the deck
    class SPFeatureCardsOfferedBottom extends SPFeature {
        public SPFeatureCardsOfferedBottom() {
            super("cards_in_lower_deck", "cards in lower deck");
        }

        public Object getValue(SPState state) {
            ArrayList<String> names = new ArrayList<>();
            for (SPCard card : state.lowerCardRow) {
                names.add(card.name);
            }
            return String.join(";", names);
        }
    }

    public static void main(String[] args) {
        new MaiNeDataMCTS();
    }
}