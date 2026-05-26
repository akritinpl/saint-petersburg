import java.util.*;
import java.io.File;
import org.nd4j.linalg.api.ndarray.INDArray;

public class FixedAlphaZeroPlayer extends SPPlayer {

    private final SPNetwork network;
    private final GameEncoder encoder;
    private final int numSimulations;
    private final double cPuct;
    private final double temperature;

    private static SPNetwork sharedNetwork = null;
    private static GameEncoder sharedEncoder = null;
    private static final Object initLock = new Object();
    private static boolean initialized = false;

    // Default constructor
    public FixedAlphaZeroPlayer() {
        super("FixedAlphaZeroPlayer");
        initializeSharedModel();
        this.network = sharedNetwork;
        this.encoder = sharedEncoder;
        this.numSimulations = 400;
        this.cPuct = 1.5;
        this.temperature = 0.0;
    }

    public FixedAlphaZeroPlayer(SPNetwork network, GameEncoder encoder,
                                int numSimulations, double cPuct, double temperature) {
        super("FixedAlphaZeroPlayer");
        this.network = network;
        this.encoder = encoder;
        this.numSimulations = numSimulations;
        this.cPuct = cPuct;
        this.temperature = temperature;
    }

    private static void initializeSharedModel() {
        if (initialized) return;
        synchronized (initLock) {
            if (initialized) return;
            System.out.println("Loading model for FixedAlphaZeroPlayer...");

            GameEncoder encoder = new GameEncoder();
            SPNetwork network = new SPNetwork(encoder.getStateSize(), encoder.getActionSize());

            File policyFile = new File("models/policy_net.zip");
            File valueFile = new File("models/value_net.zip");
            if (policyFile.exists() && valueFile.exists()) {
                try {
                    network.load("models/policy_net.zip", "models/value_net.zip");
                    System.out.println("Model loaded.");
                } catch (Exception e) {
                    System.err.println("Load failed: " + e.getMessage());
                }
            } else {
                System.err.println("No model in 'models/'. Run AlphaZeroMain first.");
            }

            sharedNetwork = network;
            sharedEncoder = encoder;
            initialized = true;
        }
    }

    @Override
    public int getAction(SPState state) {
        List<SPAction> legal = state.getLegalActions();
        if (legal.isEmpty()) return -1;

        ActionResult res = selectActionWithPolicy(state, legal);
        SPAction chosen = res.action;

        // Find the action index by comparing with legal actions
        for (int i = 0; i < legal.size(); i++) {
            if (actionsMatch(legal.get(i), chosen)) {
                return i;
            }
        }
        
        // Fallback: use first non-pass action
        for (int i = 0; i < legal.size(); i++) {
            if (!(legal.get(i) instanceof SPPassAction)) {
                System.err.println("Couldn't match action, using first non-pass");
                return i;
            }
        }
        
        return 0;
    }

    public SPAction selectAction(SPState state) {
        List<SPAction> legal = state.getLegalActions();
        if (legal.isEmpty()) return null;

        ActionResult res = selectActionWithPolicy(state, legal);
        return res.action;
    }

    public ActionResult selectActionWithPolicy(SPState state, List<SPAction> legal) {
        MCTSNode root = search(state, legal);

        List<SPAction> actions = new ArrayList<>();
        List<Integer> visits = new ArrayList<>();
        for (Map.Entry<SPAction, MCTSNode> e : root.getChildren().entrySet()) {
            actions.add(e.getKey());
            visits.add(e.getValue().getVisitCount());
        }

        if (actions.isEmpty()) {
            System.err.println("MCTS: No expansion. Using random.");
            SPAction rand = legal.get((int)(Math.random() * legal.size()));
            List<MCTSNode.ActionProb> pol = new ArrayList<>();
            double p = 1.0 / legal.size();
            for (SPAction a : legal) pol.add(new MCTSNode.ActionProb(a, p));
            return new ActionResult(rand, pol);
        }

        SPAction chosen = selectByVisits(actions, visits);
        List<MCTSNode.ActionProb> policy = buildPolicy(legal, actions, visits);
        return new ActionResult(chosen, policy);
    }

    private MCTSNode search(SPState rootState, List<SPAction> rootLegal) {
        MCTSNode root = new MCTSNode(rootState.clone(), null, null, 0.0);

        long start = System.currentTimeMillis();
        int sim = 0;
        while (sim < numSimulations && (System.currentTimeMillis() - start) < 2000) {
            MCTSNode node = root;
            List<MCTSNode> path = new ArrayList<>();
            path.add(node);

            while (node.isExpanded() && !node.getChildren().isEmpty()) {
                node = node.selectChild(cPuct);
                path.add(node);
            }

            SPState currentState = node.getState();
            double value;

            if (currentState.isGameOver()) {
                boolean[] winners = currentState.isWinner;
                if (winners == null) {
                    winners = new boolean[currentState.numPlayers];
                    int max = Arrays.stream(currentState.playerPoints).max().orElse(0);
                    for (int p = 0; p < currentState.numPlayers; p++) {
                        winners[p] = currentState.playerPoints[p] == max;
                    }
                }
                value = winners[currentState.playerTurn] ? 1.0 : -1.0;
            } else {
                try {
                    INDArray vec = encoder.encodeState(currentState);
                    SPNetwork.NetworkOutput out = network.predict(vec);
                    List<SPAction> currentLegal = currentState.getLegalActions();
                    List<MCTSNode.ActionProb> probs = encoder.filterLegalActions(out.policy, currentLegal, currentState);
                    if (!node.isExpanded() && !probs.isEmpty()) {
                        node.expand(probs, currentLegal);
                    }
                    value = out.value;
                } catch (Exception e) {
                    System.err.println("Network failed – falling back to uniform expansion");
                    List<SPAction> currentLegal = currentState.getLegalActions();
                    List<MCTSNode.ActionProb> uniformProbs = new ArrayList<>();
                    double uniformProb = currentLegal.isEmpty() ? 0.0 : 1.0 / currentLegal.size();
                    for (SPAction action : currentLegal) {
                        uniformProbs.add(new MCTSNode.ActionProb(action, uniformProb));
                    }
                    if (!node.isExpanded() && !uniformProbs.isEmpty()) {
                        node.expand(uniformProbs, currentLegal);
                    }
                    value = 0.0;
                }
            }

            for (int i = path.size() - 1; i >= 0; i--) {
                path.get(i).update(value);
                value = -value;
            }
            sim++;
        }

        return root;
    }

    private SPAction selectByVisits(List<SPAction> actions, List<Integer> visits) {
        int best = 0;
        for (int i = 1; i < visits.size(); i++) {
            if (visits.get(i) > visits.get(best)) {
                best = i;
            }
        }
        return actions.get(best);
    }

    private List<MCTSNode.ActionProb> buildPolicy(List<SPAction> all, List<SPAction> visited, List<Integer> visits) {
        int total = visits.stream().mapToInt(Integer::intValue).sum();
        Map<String, Double> map = new HashMap<>();
        if (total > 0) {
            for (int i = 0; i < visited.size(); i++) {
                map.put(getActionKey(visited.get(i)), (double)visits.get(i) / total);
            }
        }
        List<MCTSNode.ActionProb> pol = new ArrayList<>();
        for (SPAction a : all) {
            pol.add(new MCTSNode.ActionProb(a, map.getOrDefault(getActionKey(a), 0.0)));
        }
        return pol;
    }

    private boolean actionsMatch(SPAction a1, SPAction a2) {
        return getActionKey(a1).equals(getActionKey(a2));
    }

    private String getActionKey(SPAction action) {
        if (action instanceof SPPassAction) {
            return "PASS";
        }
        if (action instanceof SPBuyAction) {
            SPBuyAction buy = (SPBuyAction) action;
            return "BUY:" + (buy.card != null ? buy.card.name : "null");
        }
        if (action instanceof SPAddToHandAction) {
            String str = action.toString();
            if (str.contains("adds ")) {
                int start = str.indexOf("adds ") + 5;
                int end = str.indexOf(" ", start);
                if (end == -1) end = str.length();
                return "ADD:" + str.substring(start, end);
            }
            return "ADD:unknown";
        }
        if (action instanceof SPObserveDeckAction) {
            SPObserveDeckAction obs = (SPObserveDeckAction) action;
            return "OBSERVE:" + obs.deckIndex;
        }
        if (action instanceof SPPubPointsAction) {
            SPPubPointsAction pub = (SPPubPointsAction) action;
            return "PUB:" + pub.points;
        }
        if (action instanceof SPDiscardAction) {
            return "DISCARD";
        }
        return action.toString();
    }

    // PUBLIC STATIC class - this is critical!
    public static class ActionResult {
        public final SPAction action;
        public final List<MCTSNode.ActionProb> mctsPolicy;
        
        public ActionResult(SPAction a, List<MCTSNode.ActionProb> p) {
            this.action = a; 
            this.mctsPolicy = p;
        }
    }
}