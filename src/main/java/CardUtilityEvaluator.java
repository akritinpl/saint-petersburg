public class CardUtilityEvaluator {

    // Feature weights — you can tune these manually or fit from data
    private double wRubles = 1.0;
    private double wVP = 1.0;
    private double wRoundsRemaining = 1.0;
    private double wWorker = 0.5;
    private double wBuilding = 0.5;
    private double wAristocrat = 0.5;
    private double wRublesXRemaining = 0.1;
    private double wVPXRemaining = 0.1;
    private double wRublesXWorker = 0.05;
    private double wVPXAristocrat = 0.05;

    public double evaluate(SPBuyAction buyAction, SPState state) {
        MaiNeRoundsRemaining predictor = new MaiNeRoundsRemaining();
        double[] features = CardUtility.extractFeatures(buyAction, state, predictor);

        // Linear combination
        double utility = 0;
        utility += wRubles * features[0];
        utility += wVP * features[1];
        utility += wRoundsRemaining * features[2];
        utility += wWorker * features[3];
        utility += wBuilding * features[4];
        utility += wAristocrat * features[5];
        utility += wRublesXRemaining * features[6];
        utility += wVPXRemaining * features[7];
        utility += wRublesXWorker * features[8];
        utility += wVPXAristocrat * features[9];

        return utility;
    }
}
