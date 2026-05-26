import java.util.List;

public class Player extends SPPlayer {

    public Player() {
        super("player_utility");
    }

    @Override
    public int getAction(SPState state) {
        CardUtilityEvaluator evaluator = new CardUtilityEvaluator();
        List<SPAction> legalActions = state.getLegalActions();

        int bestIndex = -1;
        double bestUtility = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < legalActions.size(); i++) {
            SPAction action = legalActions.get(i);
            if (action instanceof SPBuyAction) {
                SPBuyAction buyAction = (SPBuyAction) action;
                double utility = evaluator.evaluate(buyAction, state);
                if (utility > bestUtility) {
                    bestUtility = utility;
                    bestIndex = i; 
                }
            }
        }

        // fallback: pick a random action if no SPBuyAction found
        if (bestIndex == -1) {
            bestIndex = (int) (Math.random() * legalActions.size());
        }

        return bestIndex;
    }

}