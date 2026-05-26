import java.util.*;
import org.nd4j.linalg.api.ndarray.INDArray;

public class ActionEncoder {
    private int actionSize;
    private List<SPAction> indexToAction;
    private Map<SPAction, Integer> actionToIndex;

    public ActionEncoder(int actionSize) {
        this.actionSize = actionSize;
        this.indexToAction = new ArrayList<>();
        this.actionToIndex = new HashMap<>();
    }

    /** 
     * Encode a specific SPAction to an index
     */
    public int encode(SPAction action) {
        return actionToIndex.getOrDefault(action, -1);
    }

    /**
     * Decode index to SPAction
     */
    public SPAction decode(int index) {
        if (index >= 0 && index < indexToAction.size()) {
            return indexToAction.get(index);
        }
        return null;
    }

    /**
     * Build the mapping from legal actions for this state
     */
    public void buildActionSpace(List<SPAction> legalActions) {
        indexToAction.clear();
        actionToIndex.clear();
        int idx = 0;

        for (SPAction action : legalActions) {
            indexToAction.add(action);
            actionToIndex.put(action, idx++);
        }

        // Pad to actionSize
        while (indexToAction.size() < actionSize) {
            indexToAction.add(null);
        }
    }

    /**
     * Filter and normalize policy probabilities for only legal actions
     */
    public List<MCTSNode.ActionProb> filterLegalActions(INDArray policyVector, List<SPAction> legalActions) {
        List<MCTSNode.ActionProb> actionProbs = new ArrayList<>();
        double totalProb = 0.0;

        for (SPAction action : legalActions) {
            int idx = encode(action);
            if (idx >= 0) {
                double prob = policyVector.getDouble(idx);
                actionProbs.add(new MCTSNode.ActionProb(action, prob));
                totalProb += prob;
            }
        }

        // Normalize probabilities
        if (totalProb > 0) {
            for (int i = 0; i < actionProbs.size(); i++) {
                MCTSNode.ActionProb ap = actionProbs.get(i);
                actionProbs.set(i, new MCTSNode.ActionProb(ap.action, ap.probability / totalProb));
            }
        } else {
            // Uniform probability if totalProb is zero
            double uniformProb = 1.0 / actionProbs.size();
            for (int i = 0; i < actionProbs.size(); i++) {
                MCTSNode.ActionProb ap = actionProbs.get(i);
                actionProbs.set(i, new MCTSNode.ActionProb(ap.action, uniformProb));
            }
        }

        return actionProbs;
    }
}