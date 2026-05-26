import java.util.List;

// AlphaZeroMain.java
public class AlphaZeroMain {
    public static void main(String[] args) {
        // ---------------- Configuration ----------------
        GameEncoder encoder = new GameEncoder();
        int stateSize = encoder.getStateSize();   
        int actionSize = encoder.getActionSize(); 
        
        System.out.println("Initializing with stateSize=" + stateSize + ", actionSize=" + actionSize);

        // ---------------- Initialize Components ----------------
        SPNetwork network = new SPNetwork(stateSize, actionSize);
        SPSimulateGame simulator = new SPSimulateGame();

        // ---------------- Training ----------------
        AlphaZeroTrainer trainer = new AlphaZeroTrainer(
                network, encoder, simulator, 10000
        );

        System.out.println("Starting training...");
        trainer.train(
                10,   // iterations
                50,   // games per iteration
                128,  // batch size
                15    // epochs
        );
        System.out.println("Training complete!");

        // ---------------- Save Trained Model ----------------
        try {
            network.save("models/policy_net.zip", "models/value_net.zip");
            System.out.println("Model saved to models/policy_net.zip and models/value_net.zip");
        } catch (Exception e) {
            System.err.println("Failed to save model: " + e.getMessage());
            e.printStackTrace();
        }

        // ---------------- Play a Demo Game ----------------
        playDemoGame(network, encoder);
    }

    private static void playDemoGame(SPNetwork network, GameEncoder encoder) {
        FixedAlphaZeroPlayer player = new FixedAlphaZeroPlayer(
                network, encoder, 50, 1.5, 0.0
        );

        SPState state = new SPState(2);
        int turn = 1;

        while (!state.isGameOver()) {
            System.out.println("----- Turn " + turn + " -----");
            System.out.println("Current State:\n" + state);

            SPAction selectedAction = player.selectAction(state);
            System.out.println("Player " + (state.playerTurn + 1) + " chooses: " + selectedAction);

            // Match action to current legal actions (fixes cloned card bug)
            SPAction matchedAction = matchActionToLegal(selectedAction, state);
            if (matchedAction == null) {
                System.err.println("Could not match action. Using first legal.");
                matchedAction = state.getLegalActions().get(0);
            }

            state = matchedAction.take(state);
            turn++;
        }

        System.out.println("Final State:\n" + state);
        boolean[] winners = state.isWinner;
        for (int i = 0; i < winners.length; i++) {
            if (winners[i]) {
                System.out.println("Player " + (i + 1) + " wins!");
            }
        }
    }

    // Fix: Match cloned action to real legal action using toString() + card name
    private static SPAction matchActionToLegal(SPAction selected, SPState state) {
        List<SPAction> legal = state.getLegalActions();
        String selStr = selected.toString();

        for (SPAction la : legal) {
            if (la.toString().equals(selStr)) return la;
        }

        // Fallback: match by card name
        String cardName = extractCardName(selected);
        if (cardName.isEmpty()) return null;

        for (SPAction la : legal) {
            if (la instanceof SPBuyAction || la instanceof SPAddToHandAction) {
                if (extractCardName(la).equals(cardName)) return la;
            }
        }
        return null;
    }

    private static String extractCardName(SPAction action) {
        String s = action.toString();
        for (String prefix : new String[]{"buys ", "adds ", "from hand: "}) {
            int i = s.indexOf(prefix);
            if (i != -1) {
                int end = s.indexOf(" ", i + prefix.length() + 1);
                if (end == -1) end = s.length();
                return s.substring(i + prefix.length(), end).trim();
            }
        }
        return "";
    }
}