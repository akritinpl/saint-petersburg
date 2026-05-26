import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.factory.Nd4j;

import java.util.List;

public class StateEncoder {
    private int stateSize;

    public StateEncoder(int stateSize) {
        this.stateSize = stateSize;
    }

    public INDArray encodeState(SPState state) {
        double[] features = new double[stateSize];
        int idx = 0;

        // Player 0 (current player) features
        features[idx++] = state.playerRubles[0] / 100.0;
        features[idx++] = state.playerPoints[0] / 100.0;

        // Player 1 (opponent) features
        features[idx++] = state.playerRubles[1] / 100.0;
        features[idx++] = state.playerPoints[1] / 100.0;

        // Current phase (one-hot encoding)
        int phase = state.phase;
        for (int i = 0; i < 4; i++) {
            features[idx++] = (phase == i) ? 1.0 : 0.0;
        }

        // Round number
        features[idx++] = state.round / 12.0;

        // Player 0 cards in tableau (workers + buildings + aristocrats + trading)
        List<SPCard> player0Cards = state.playerWorkers.get(0);
        int[] cardTypeCounts = new int[4];
        for (SPCard card : player0Cards) {
            int typeIdx = getTypeIndex(card);
            if (typeIdx >= 0) cardTypeCounts[typeIdx]++;
        }
        for (int count : cardTypeCounts) features[idx++] = count / 10.0;

        // Player 1 cards
        List<SPCard> player1Cards = state.playerWorkers.get(1);
        int[] oppCardTypeCounts = new int[4];
        for (SPCard card : player1Cards) {
            int typeIdx = getTypeIndex(card);
            if (typeIdx >= 0) oppCardTypeCounts[typeIdx]++;
        }
        for (int count : oppCardTypeCounts) features[idx++] = count / 10.0;

        // Market cards (upper + lower row)
        List<SPCard> marketCards = state.upperCardRow;
        marketCards.addAll(state.lowerCardRow);
        for (int i = 0; i < 8; i++) {
            if (i < marketCards.size()) {
                SPCard card = marketCards.get(i);
                features[idx++] = card.cost / 20.0;
                features[idx++] = getTypeIndex(card) / 3.0;
                features[idx++] = card.rubles / 10.0;
                features[idx++] = card.points / 10.0;
            } else {
                features[idx++] = 0;
                features[idx++] = 0;
                features[idx++] = 0;
                features[idx++] = 0;
            }
        }

        // Deck counts
        int[] deckCounts = new int[4];
        for (SPCard card : state.workerDeck) deckCounts[0]++;
        for (SPCard card : state.buildingDeck) deckCounts[1]++;
        for (SPCard card : state.aristocratDeck) deckCounts[2]++;
        for (SPCard card : state.tradingDeck) deckCounts[3]++;
        for (int count : deckCounts) features[idx++] = count / 30.0;

        return Nd4j.create(features).reshape(1, stateSize);
    }

    public int getStateSize() {
        return stateSize;
    }

    /** Helper method to map SPCard to type index */
    private static int getTypeIndex(SPCard card) {
        if (card.isWorker) return 0;
        if (card.isBuilding) return 1;
        if (card.isAristocrat) return 2;
        if (card.isTrading) return 3;
        return -1; 
    }
}