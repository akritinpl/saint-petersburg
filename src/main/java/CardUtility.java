public class CardUtility {

    public static double[] extractFeatures(SPBuyAction buyAction, SPState state, MaiNeRoundsRemaining predictor) {

        SPCard card = buyAction.card;
    
        double rubles = card.rubles;
        double vp = card.points;

        double roundsRemaining = predictor.predictRoundsRemaining(state);

        if (roundsRemaining <= 0) {
            roundsRemaining = 1.0;
        }
    
        // Card type dummies
        double Worker = card.isWorker ? 1 : 0;
        double Building = card.isBuilding ? 1 : 0;
        double Aristocrat = card.isAristocrat ? 1 : 0;
    
        // Interaction terms
        double rublesXRemaining = rubles * roundsRemaining;      
        double vpXRemaining = vp * (1.0 / roundsRemaining); 
        double rublesXWorker = rubles * Worker;
        double vpXAristocrat = vp * Aristocrat;
    
        return new double[]{
            rubles, vp, roundsRemaining, Worker, Building, Aristocrat,
            rublesXRemaining, vpXRemaining, rublesXWorker, vpXAristocrat
        };
    }   
    
}
