import java.util.*;

public class MCTSNode {
    private final SPState state;
    private final MCTSNode parent;
    private final SPAction action;
    private final double priorProb;

    private final Map<SPAction, MCTSNode> children = new HashMap<>();
    private int visitCount = 0;
    private double valueSum = 0.0;
    private boolean isExpanded = false;

    public MCTSNode(SPState state, MCTSNode parent, SPAction action, double priorProb) {
        this.state = state;
        this.parent = parent;
        this.action = action;
        this.priorProb = priorProb;
    }

    public double getValue() {
        return visitCount == 0 ? 0.0 : valueSum / visitCount;
    }

    public double getUCTScore(int parentVisitCount, double cPuct) {
        double q = getValue();
        double u = cPuct * priorProb * Math.sqrt(parentVisitCount) / (1 + visitCount);
        return q + u;
    }

    public MCTSNode selectChild(double cPuct) {
        MCTSNode best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (MCTSNode child : children.values()) {
            double score = child.getUCTScore(visitCount, cPuct);
            if (score > bestScore) {
                bestScore = score;
                best = child;
            }
        }
        return best;
    }

    /**
     * FIXED: Now properly pairs actions with their probabilities
     */
    public void expand(List<ActionProb> actionProbs, List<SPAction> legalActions) {
        if (isExpanded) return;
        isExpanded = true;

        // Build map of action -> probability for O(1) lookup
        Map<String, Double> probMap = new HashMap<>();
        for (ActionProb ap : actionProbs) {
            String key = getActionKey(ap.action);
            probMap.put(key, ap.probability);
        }

        // Expand each legal action with its corresponding probability
        for (SPAction action : legalActions) {
            try {
                String key = getActionKey(action);
                double prob = probMap.getOrDefault(key, 1.0 / legalActions.size());

                SPState clone = (SPState) state.clone();
                SPState next = action.take(clone);
                
                if (next == null) {
                    System.err.println("expand: null state after " + action);
                    continue;
                }

                MCTSNode child = new MCTSNode(next, this, action, prob);
                children.put(action, child);
            } catch (Exception e) {
                System.err.println("expand error on " + action + ": " + e.getMessage());
            }
        }
    }

    /**
     * Create a unique key for action matching that works across cloned states
     */
    private String getActionKey(SPAction action) {
        if (action instanceof SPPassAction) {
            return "PASS";
        }
        if (action instanceof SPBuyAction) {
            SPBuyAction buy = (SPBuyAction) action;
            return "BUY:" + (buy.card != null ? buy.card.name : "null");
        }
        if (action instanceof SPAddToHandAction) {
            // Extract card name from toString
            String str = action.toString();
            if (str.contains("adds ")) {
                int start = str.indexOf("adds ") + 5;
                int end = str.indexOf(" ", start);
                if (end == -1) end = str.length();
                String cardName = str.substring(start, end);
                return "ADD:" + cardName;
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

    public void forceExpand(List<SPAction> legalActions) {
        if (isExpanded) return;
        isExpanded = true;

        double uniform = 1.0 / legalActions.size();
        for (SPAction a : legalActions) {
            try {
                SPState next = a.take((SPState) state.clone());
                if (next != null) {
                    MCTSNode child = new MCTSNode(next, this, a, uniform);
                    children.put(a, child);
                }
            } catch (Exception ignored) { }
        }
    }

    public void update(double value) {
        visitCount++;
        valueSum += value;
    }

    public void backpropagate(double value) {
        MCTSNode n = this;
        while (n != null) {
            n.update(value);
            value = -value;
            n = n.parent;
        }
    }

    public SPState getState() { return state; }
    public Map<SPAction, MCTSNode> getChildren() { return children; }
    public int getVisitCount() { return visitCount; }
    public boolean isExpanded() { return isExpanded; }

    @Override
    public String toString() {
        return String.format("Node[vis=%d, val=%.3f, exp=%b, kids=%d]",
                visitCount, getValue(), isExpanded, children.size());
    }

    /**
     * PUBLIC STATIC nested class - must be accessible from other classes
     */
    public static class ActionProb {
        public final SPAction action;
        public final double probability;

        public ActionProb(SPAction action, double probability) {
            this.action = action;
            this.probability = probability;
        }
    }
}