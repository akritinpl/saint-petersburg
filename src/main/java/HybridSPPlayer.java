import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * HybridSPPlayer
 * Combines:
 *  - Heuristic evaluation of SPState
 *  - Learned value blending (Q-learning style)
 *  - ε-greedy exploration
 *  - Monte Carlo Tree Search (MCTS)
 *
 * Designed for Saint Petersburg board game AI.
 */
public class HybridSPPlayer extends SPPlayer {

    private static final double EPSILON = 0.10;        // exploration rate
    private static final double ALPHA_HEURISTIC = 0.3; // heuristic blending weight
    private static final int MCTS_ITERATIONS = 1500;   // number of search iterations
    private static final double UCT_C = 1.4;           // exploration constant for MCTS

    private final Random rand = new Random();
    private final ValueNetwork valueNet;
    private final SimpleMCTS mcts;

    public HybridSPPlayer() {
        super("HybridSPPlayer");
        this.valueNet = new ValueNetwork();
        this.mcts = new SimpleMCTS(valueNet, ALPHA_HEURISTIC, UCT_C);
    }

    /**
     * Converts from SPState -> index of chosen action.
     * Uses ε-greedy and MCTS + heuristic + Q-learning hybrid evaluation.
     */
    @Override
    public int getAction(SPState state) {
        ArrayList<SPAction> legal = state.getLegalActions();
        if (legal.isEmpty()) return -1;

        // ε-greedy exploration
        if (rand.nextDouble() < EPSILON) {
            return rand.nextInt(legal.size());
        }

        SPAction mctsAction = mcts.runSearch(state, MCTS_ITERATIONS);
        int randomChoice = rand.nextInt(legal.size());

        if (mctsAction == null) {
            System.out.println("MCTS failed, using heuristic fallback");
        } else {
            System.out.println("MCTS recommended: " + mctsAction);
            System.out.println("Random would choose: " + legal.get(randomChoice));
        }

        // Run MCTS
        SPAction bestAction = mcts.runSearch(state, MCTS_ITERATIONS);

        // If MCTS failed to produce anything, fallback to heuristic/random
        if (bestAction == null) {
            return getBestHeuristicAction(state, legal);
        }

        // Try fast identity / equals match first
        int idx = legal.indexOf(bestAction);
        if (idx >= 0) return idx;

        // If indexOf failed, find semantic match
        idx = findMatchingActionIndex(legal, bestAction, state);
        if (idx >= 0) return idx;

        // As a last resort, pick the action that yields the highest blended value.
        return getBestHeuristicAction(state, legal);
    }

    /**
     * Helper method to get the best action based on heuristic evaluation
     */
    private int getBestHeuristicAction(SPState state, List<SPAction> legalActions) {
        int bestIdx = 0;
        double bestVal = Double.NEGATIVE_INFINITY;
        
        for (int i = 0; i < legalActions.size(); i++) {
            SPAction a = legalActions.get(i);
            try {
                SPState next = (SPState) state.clone();
                next = a.take(next);
                double v = ALPHA_HEURISTIC * valueNet.predictValue(next) + 
                          (1 - ALPHA_HEURISTIC) * heuristicEval(next);
                if (v > bestVal) {
                    bestVal = v;
                    bestIdx = i;
                }
            } catch (Exception e) {
                // If simulation fails, continue with other actions
                continue;
            }
        }
        return bestIdx;
    }

    // ===================== Heuristic Evaluation =====================

    /**
     * A simple heuristic based on visible features of SPState.
     * Adjust weights empirically or with data.
     */
    public static double heuristicEval(SPState state) {
        if (state == null) return 0.0;
        
        double money = 0;
        double score = 0;
        double buildings = 0;
        double workers = 0;
        double aristocrats = 0;

        // Aggregate across all players
        for (int i = 0; i < state.numPlayers; i++) {
            money += state.playerRubles[i];
            score += state.playerPoints[i];
            buildings += state.playerBuildings.get(i).size();
            workers += state.playerWorkers.get(i).size();
            aristocrats += state.playerAristocrats.get(i).size();
        }

        double roundsRemaining = Math.max(0, 10 - state.round); // ensure non-negative

        // Weighted combination
        double value = 0.4 * score
                + 0.2 * money
                + 0.15 * buildings
                + 0.15 * workers
                + 0.1 * aristocrats
                - 0.05 * roundsRemaining;

        // Normalize roughly to [-1, 1]
        return Math.tanh(value / 100.0);
    }

    // ===================== Value Network Stub =====================

    public static class ValueNetwork {
        private final Map<String, Double> qValues = new HashMap<>();

        /** Simple Q-learning style update. */
        public void updateValue(SPState s, double reward, double nextVal, double alpha) {
            if (s == null) return;
            
            String key = encodeState(s);
            double old = qValues.getOrDefault(key, 0.0);
            double updated = old + alpha * (reward + 0.9 * nextVal - old);
            qValues.put(key, updated);
        }

        /** Returns learned or heuristic value estimate. */
        public double predictValue(SPState s) {
            if (s == null) return 0.0;
            return qValues.getOrDefault(encodeState(s), heuristicEval(s));
        }

        /** Simple string-based feature encoding. */
        private String encodeState(SPState s) {
            if (s == null) return "null";
            
            double money = 0, score = 0, b = 0, w = 0, a = 0;
            for (int i = 0; i < s.numPlayers; i++) {
                money += s.playerRubles[i];
                score += s.playerPoints[i];
                b += s.playerBuildings.get(i).size();
                w += s.playerWorkers.get(i).size();
                a += s.playerAristocrats.get(i).size();
            }
            return String.format("%.1f-%.1f-%.1f-%.1f-%.1f-%d",
                    money, score, b, w, a, s.round);
        }
    }

    // ===================== Monte Carlo Tree Search =====================

    public static class SimpleMCTS {
        private final ValueNetwork valueNet;
        private final double alpha;
        private final double uctC;
        private final Random rng = ThreadLocalRandom.current();

        public SimpleMCTS(ValueNetwork net, double alpha, double uctC) {
            this.valueNet = net;
            this.alpha = alpha;
            this.uctC = uctC;
        }

        public SPAction runSearch(SPState root, int iterations) {
            if (root == null || root.isGameOver()) return null;
            
            Node rootNode = new Node(root, null, null);
            for (int i = 0; i < iterations; i++) {
                Node leaf = select(rootNode);
                if (leaf == null) continue;
                
                double value = simulate(leaf.state);
                backpropagate(leaf, value);
            }
            return bestAction(rootNode);
        }

        private Node select(Node node) {
            if (node == null) return null;
            
            Node current = node;
            while (!current.state.isGameOver() && current.isFullyExpanded()) {
                Node next = current.bestUCTChild(uctC);
                if (next == null) break;
                current = next;
            }
            
            if (!current.state.isGameOver() && !current.isFullyExpanded()) {
                return current.expand();
            }
            return current;
        }

        private double simulate(SPState state) {
            if (state == null) return 0.0;
            
            double vNet = valueNet.predictValue(state);
            double vHeur = HybridSPPlayer.heuristicEval(state);
            return alpha * vNet + (1 - alpha) * vHeur;
        }

        private void backpropagate(Node node, double value) {
            Node current = node;
            while (current != null) {
                current.visits++;
                current.totalValue += value;
                current = current.parent;
            }
        }

        private SPAction bestAction(Node root) {
            if (root == null || root.children.isEmpty()) return null;
            
            return root.children.stream()
                    .max(Comparator.comparingInt(n -> n.visits))
                    .map(n -> n.action)
                    .orElse(null);
        }

        private class Node {
            SPState state;
            Node parent;
            SPAction action;
            List<Node> children = new ArrayList<>();
            double totalValue = 0.0;
            int visits = 0;

            Node(SPState s, Node p, SPAction a) {
                this.state = s;
                this.parent = p;
                this.action = a;
            }

            boolean isFullyExpanded() {
                if (state == null) return true;
                return children.size() >= state.getLegalActions().size();
            }

            Node expand() {
                if (state == null) return this;
                
                ArrayList<SPAction> legal = state.getLegalActions();
                if (legal.isEmpty()) return this;

                // Find an unexpanded action
                Set<SPAction> expandedActions = new HashSet<>();
                for (Node child : children) {
                    expandedActions.add(child.action);
                }

                for (SPAction action : legal) {
                    if (!expandedActions.contains(action)) {
                        try {
                            SPState nextState = (SPState) state.clone();
                            nextState = action.take(nextState);
                            Node childNode = new Node(nextState, this, action);
                            children.add(childNode);
                            return childNode;
                        } catch (Exception e) {
                            // If action application fails, skip this action
                            continue;
                        }
                    }
                }
                return this; // No valid expansion found
            }

            Node bestUCTChild(double c) {
                if (children.isEmpty()) return null;
                
                double logParentVisits = Math.log(Math.max(1, this.visits));
                
                return children.stream()
                        .max(Comparator.comparingDouble(child -> {
                            double exploitation = child.totalValue / (child.visits + 1e-6);
                            double exploration = c * Math.sqrt(logParentVisits / (child.visits + 1e-6));
                            return exploitation + exploration;
                        }))
                        .orElse(null);
            }
        }
    }

    /**
     * Find an index in 'legal' whose action semantically matches 'target'.
     * Tries:
     *  1) same class and same important fields (naive reflection-free checks)
     *  2) fallback to comparing toString()
     */
    private int findMatchingActionIndex(List<SPAction> legal, SPAction target, SPState rootState) {
        if (legal == null || target == null || rootState == null) return -1;
        
        // First pass: same class and (if available) compare key fields for common action types.
        for (int i = 0; i < legal.size(); i++) {
            SPAction a = legal.get(i);
            if (a.getClass() == target.getClass()) {
                if (actionsAreEqual(a, target)) {
                    return i;
                }
            }
        }

        // Second pass: compare resulting state fingerprints (slower)
        String targetFingerprint = getStateFingerprint(rootState, target);
        if (targetFingerprint != null) {
            for (int i = 0; i < legal.size(); i++) {
                String legalFingerprint = getStateFingerprint(rootState, legal.get(i));
                if (targetFingerprint.equals(legalFingerprint)) {
                    return i;
                }
            }
        }

        return -1;
    }

    /**
     * Helper method to compare actions for equality based on their type
     */
    private boolean actionsAreEqual(SPAction a, SPAction b) {
        // You'll need to implement this based on your actual SPAction subclasses
        // This is a placeholder - replace with your actual action comparison logic
        return a.equals(b) || a.toString().equals(b.toString());
    }

    /**
     * Helper method to get a fingerprint of the state after applying an action
     */
    private String getStateFingerprint(SPState state, SPAction action) {
        try {
            SPState nextState = (SPState) state.clone();
            nextState = action.take(nextState);
            return nextState.toString();
        } catch (Exception e) {
            return null;
        }
    }
}