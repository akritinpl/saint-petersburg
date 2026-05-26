import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.factory.Nd4j;

public class GameEncoder {
    
    // Feature dimensions
    private static final int PLAYER_FEATURES = 12;
    private static final int MAX_PLAYERS = 4;
    private static final int GAME_STATE_FEATURES = 10;
    private static final int CARD_FEATURES = 8;
    private static final int MAX_MARKET_CARDS = 8;
    private static final int MAX_HAND_CARDS = 4;
    private static final int DECK_FEATURES = 4;
    
    // Action space structure (fixed indices)
    private static final int BUY_UPPER_START = 0;
    private static final int BUY_UPPER_SIZE = 8;
    private static final int BUY_LOWER_START = 8;
    private static final int BUY_LOWER_SIZE = 8;
    private static final int BUY_HAND_START = 16;
    private static final int BUY_HAND_SIZE = 4;
    private static final int ADD_UPPER_START = 20;
    private static final int ADD_UPPER_SIZE = 8;
    private static final int ADD_LOWER_START = 28;
    private static final int ADD_LOWER_SIZE = 8;
    private static final int OBSERVE_START = 36;
    private static final int OBSERVE_SIZE = 4;
    private static final int PASS_INDEX = 40;
    private static final int PUB_POINTS_START = 41;
    private static final int PUB_POINTS_SIZE = 26;
    private static final int DISCARD_OBSERVED = 67;
    private static final int ADD_OBSERVED = 68;
    
    private static final int ACTION_SIZE = 69;
    
    private final int stateSize;
    private final int actionSize;
    
    public GameEncoder() {
        this.stateSize = PLAYER_FEATURES * MAX_PLAYERS 
                       + GAME_STATE_FEATURES
                       + CARD_FEATURES * MAX_MARKET_CARDS
                       + CARD_FEATURES * MAX_HAND_CARDS
                       + DECK_FEATURES;
        this.actionSize = ACTION_SIZE;
        
        System.out.println("GameEncoder initialized: stateSize=" + stateSize + ", actionSize=" + actionSize);
    }
    
    public GameEncoder(int ignoredStateSize, int ignoredActionSize) {
        this();
    }
    
    // ================= STATE ENCODING =================
    
    public INDArray encodeState(SPState state) {
        List<Double> features = new ArrayList<>();
        int currentPlayer = state.playerTurn;
        
        // Current player first
        encodePlayerFeatures(features, state, currentPlayer, true);
        
        // Opponents in relative order
        for (int offset = 1; offset < state.numPlayers; offset++) {
            int opponentIdx = (currentPlayer + offset) % state.numPlayers;
            encodePlayerFeatures(features, state, opponentIdx, false);
        }
        
        // Padding for unused player slots
        for (int i = state.numPlayers; i < MAX_PLAYERS; i++) {
            for (int j = 0; j < PLAYER_FEATURES; j++) {
                features.add(0.0);
            }
        }
        
        encodeGameState(features, state);
        
        // Market cards
        List<SPCard> market = new ArrayList<>(state.upperCardRow);
        market.addAll(state.lowerCardRow);
        for (int i = 0; i < MAX_MARKET_CARDS; i++) {
            if (i < market.size()) {
                encodeCard(features, market.get(i));
            } else {
                addCardPadding(features);
            }
        }
        
        // Current player's hand
        List<SPCard> hand = state.playerHands.get(currentPlayer);
        for (int i = 0; i < MAX_HAND_CARDS; i++) {
            if (i < hand.size()) {
                encodeCard(features, hand.get(i));
            } else {
                addCardPadding(features);
            }
        }
        
        // Deck information
        features.add(normalize(state.workerDeck.size(), 30));
        features.add(normalize(state.buildingDeck.size(), 30));
        features.add(normalize(state.aristocratDeck.size(), 30));
        features.add(normalize(state.tradingDeck.size(), 30));
        
        double[] arr = features.stream().mapToDouble(Double::doubleValue).toArray();
        return Nd4j.create(arr).reshape(1, stateSize);
    }
    
    private void encodePlayerFeatures(List<Double> features, SPState state, int playerIdx, boolean isCurrent) {
        features.add(normalize(state.playerRubles[playerIdx], 100));
        features.add(normalize(state.playerPoints[playerIdx], 100));
        
        features.add(normalize(state.playerWorkers.get(playerIdx).size(), 15));
        features.add(normalize(state.playerBuildings.get(playerIdx).size(), 15));
        features.add(normalize(state.playerAristocrats.get(playerIdx).size(), 15));
        features.add(normalize(state.playerHands.get(playerIdx).size(), 5));
        
        int rublesPerRound = calculateRublesPerRound(state, playerIdx);
        int pointsPerRound = calculatePointsPerRound(state, playerIdx);
        features.add(normalize(rublesPerRound, 50));
        features.add(normalize(pointsPerRound, 50));
        
        int uniqueAristocrats = state.getNumUniqueAristocrats(playerIdx);
        features.add(normalize(uniqueAristocrats, 10));
        
        boolean hasWarehouse = hasCard(state.playerBuildings.get(playerIdx), "Warehouse");
        boolean hasObservatory = hasCard(state.playerBuildings.get(playerIdx), "Observatory");
        boolean hasPub = hasCard(state.playerBuildings.get(playerIdx), "Pub");
        features.add(hasWarehouse ? 1.0 : 0.0);
        features.add(hasObservatory ? 1.0 : 0.0);
        features.add(hasPub ? 1.0 : 0.0);
    }
    
    private void encodeGameState(List<Double> features, SPState state) {
        features.add(normalize(state.round, 12));
        features.add(normalize(state.phase, 5));
        
        for (int i = 0; i < 6; i++) {
            features.add(state.phase == i ? 1.0 : 0.0);
        }
        
        int currentPlayer = state.playerTurn;
        int startingAdvantage = 0;
        for (int phase = 0; phase < SPState.NUM_DECKS; phase++) {
            if (state.startingPlayer[phase] == currentPlayer) {
                startingAdvantage++;
            }
        }
        features.add(normalize(startingAdvantage, 4));
        features.add(state.observedCard != null ? 1.0 : 0.0);
    }
    
    private void encodeCard(List<Double> features, SPCard card) {
        features.add(normalize(card.cost, 20));
        features.add(normalize(card.rubles, 10));
        features.add(normalize(card.points, 10));
        
        features.add(card.isWorker ? 1.0 : 0.0);
        features.add(card.isBuilding ? 1.0 : 0.0);
        features.add(card.isAristocrat ? 1.0 : 0.0);
        features.add(card.isTrading ? 1.0 : 0.0);
        
        String name = card.name;
        features.add(name.equals("Observatory") || name.equals("Warehouse") || 
                    name.equals("Pub") || name.equals("Carpenter Workshop") || 
                    name.equals("Gold Smelter") ? 1.0 : 0.0);
    }
    
    private void addCardPadding(List<Double> features) {
        for (int i = 0; i < CARD_FEATURES; i++) {
            features.add(0.0);
        }
    }
    
    private double normalize(int value, int max) {
        return Math.min(1.0, (double) value / max);
    }
    
    private int calculateRublesPerRound(SPState state, int playerIdx) {
        int total = 0;
        for (SPCard c : state.playerWorkers.get(playerIdx)) total += c.rubles;
        for (SPCard c : state.playerBuildings.get(playerIdx)) total += c.rubles;
        for (SPCard c : state.playerAristocrats.get(playerIdx)) total += c.rubles;
        return total;
    }
    
    private int calculatePointsPerRound(SPState state, int playerIdx) {
        int total = 0;
        for (SPCard c : state.playerWorkers.get(playerIdx)) total += c.points;
        for (SPCard c : state.playerBuildings.get(playerIdx)) total += c.points;
        for (SPCard c : state.playerAristocrats.get(playerIdx)) total += c.points;
        return total;
    }
    
    private boolean hasCard(List<SPCard> cards, String cardName) {
        return cards.stream().anyMatch(c -> c.name.equals(cardName));
    }
    
    public int getStateSize() {
        return stateSize;
    }
    
    // ================= ACTION ENCODING (FIXED) =================
    
    /**
     * CRITICAL FIX: Generate consistent action keys that work across cloned states
     */
    private String getActionKey(SPAction action, SPState state) {
        if (action instanceof SPPassAction) {
            return "PASS";
        }
        
        if (action instanceof SPBuyAction) {
            SPBuyAction buy = (SPBuyAction) action;
            String cardName = buy.card != null ? buy.card.name : "null";
            
            // Determine source type
            String sourceType;
            if (buy.cardSource == state.upperCardRow) {
                sourceType = "upper";
            } else if (buy.cardSource == state.lowerCardRow) {
                sourceType = "lower";
            } else if (buy.cardSource != null) {
                sourceType = "hand";
            } else {
                sourceType = "observed";
            }
            
            return "BUY:" + sourceType + ":" + cardName;
        }
        
        if (action instanceof SPAddToHandAction) {
            if (state.observedCard != null) {
                return "ADD:observed";
            }
            
            // Extract card name from action string
            String actionStr = action.toString();
            if (actionStr.contains("adds ")) {
                int start = actionStr.indexOf("adds ") + 5;
                int end = actionStr.indexOf(" ", start);
                if (end == -1) end = actionStr.length();
                String cardName = actionStr.substring(start, end).trim();
                
                // Check which row it's from
                for (SPCard card : state.upperCardRow) {
                    if (card.name.equals(cardName)) {
                        return "ADD:upper:" + cardName;
                    }
                }
                for (SPCard card : state.lowerCardRow) {
                    if (card.name.equals(cardName)) {
                        return "ADD:lower:" + cardName;
                    }
                }
                return "ADD:unknown:" + cardName;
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
    
    /**
     * CRITICAL FIX: Encode action using consistent key generation
     */
    public int encodeAction(SPAction action, SPState state) {
        if (action instanceof SPPassAction) {
            return PASS_INDEX;
        }
        
        if (action instanceof SPBuyAction) {
            SPBuyAction buy = (SPBuyAction) action;
            String cardName = buy.card != null ? buy.card.name : null;
            
            if (cardName == null) return -1;
            
            if (buy.cardSource == state.upperCardRow) {
                for (int i = 0; i < state.upperCardRow.size() && i < BUY_UPPER_SIZE; i++) {
                    if (state.upperCardRow.get(i).name.equals(cardName)) {
                        return BUY_UPPER_START + i;
                    }
                }
            }
            else if (buy.cardSource == state.lowerCardRow) {
                for (int i = 0; i < state.lowerCardRow.size() && i < BUY_LOWER_SIZE; i++) {
                    if (state.lowerCardRow.get(i).name.equals(cardName)) {
                        return BUY_LOWER_START + i;
                    }
                }
            }
            else if (buy.cardSource != null) {
                List<SPCard> hand = state.playerHands.get(state.playerTurn);
                for (int i = 0; i < hand.size() && i < BUY_HAND_SIZE; i++) {
                    if (hand.get(i).name.equals(cardName)) {
                        return BUY_HAND_START + i;
                    }
                }
            }
            else {
                return ADD_OBSERVED;
            }
        }
        
        if (action instanceof SPAddToHandAction) {
            if (state.observedCard != null) {
                return ADD_OBSERVED;
            }
            
            // Extract card name from action
            String actionStr = action.toString();
            String cardName = null;
            
            if (actionStr.contains("adds ")) {
                int start = actionStr.indexOf("adds ") + 5;
                int end = actionStr.indexOf(" ", start);
                if (end == -1) end = actionStr.length();
                cardName = actionStr.substring(start, end).trim();
            }
            
            if (cardName != null) {
                // Check upper row
                for (int i = 0; i < state.upperCardRow.size() && i < ADD_UPPER_SIZE; i++) {
                    if (state.upperCardRow.get(i).name.equals(cardName)) {
                        return ADD_UPPER_START + i;
                    }
                }
                
                // Check lower row
                for (int i = 0; i < state.lowerCardRow.size() && i < ADD_LOWER_SIZE; i++) {
                    if (state.lowerCardRow.get(i).name.equals(cardName)) {
                        return ADD_LOWER_START + i;
                    }
                }
            }
        }
        
        if (action instanceof SPObserveDeckAction) {
            SPObserveDeckAction obs = (SPObserveDeckAction) action;
            if (obs.deckIndex >= 0 && obs.deckIndex < OBSERVE_SIZE) {
                return OBSERVE_START + obs.deckIndex;
            }
        }
        
        if (action instanceof SPPubPointsAction) {
            SPPubPointsAction pub = (SPPubPointsAction) action;
            if (pub.points >= 0 && pub.points <= 25) {
                return PUB_POINTS_START + pub.points;
            }
        }
        
        if (action instanceof SPDiscardAction) {
            return DISCARD_OBSERVED;
        }
        
        return -1;
    }
    
    /**
     * CRITICAL FIX: Properly filter and normalize action probabilities
     * Legacy signature for compatibility
     */
    public List<MCTSNode.ActionProb> filterLegalActions(INDArray policy, List<SPAction> legalActions) {
        return filterLegalActions(policy, legalActions, null);
    }
    
    /**
     * CRITICAL FIX: Properly filter and normalize action probabilities
     */
    public List<MCTSNode.ActionProb> filterLegalActions(INDArray policy, List<SPAction> legalActions, SPState state) {
        List<MCTSNode.ActionProb> filtered = new ArrayList<>();
        double totalProb = 0.0;
        
        // Build a map of action key -> (action, probability)
        Map<String, ActionProbPair> actionMap = new HashMap<>();
        
        for (SPAction action : legalActions) {
            int actionIndex = encodeAction(action, state);
            
            if (actionIndex >= 0 && actionIndex < policy.size(1)) {
                double prob = policy.getDouble(0, actionIndex);
                String key = getActionKey(action, state);
                
                // If we've seen this key before, use the max probability
                if (actionMap.containsKey(key)) {
                    ActionProbPair existing = actionMap.get(key);
                    if (prob > existing.probability) {
                        actionMap.put(key, new ActionProbPair(action, prob));
                    }
                } else {
                    actionMap.put(key, new ActionProbPair(action, prob));
                }
                
                totalProb += prob;
            } else {
                // Action couldn't be encoded, give it uniform fallback
                String key = getActionKey(action, state);
                if (!actionMap.containsKey(key)) {
                    actionMap.put(key, new ActionProbPair(action, 0.01));
                    totalProb += 0.01;
                }
            }
        }
        
        // Normalize
        if (totalProb > 0) {
            for (ActionProbPair pair : actionMap.values()) {
                double normalizedProb = pair.probability / totalProb;
                filtered.add(new MCTSNode.ActionProb(pair.action, normalizedProb));
            }
        } else {
            // Fallback to uniform
            double uniformProb = 1.0 / legalActions.size();
            for (SPAction action : legalActions) {
                filtered.add(new MCTSNode.ActionProb(action, uniformProb));
            }
        }
        
        return filtered;
    }
    
    private static class ActionProbPair {
        final SPAction action;
        final double probability;
        
        ActionProbPair(SPAction action, double probability) {
            this.action = action;
            this.probability = probability;
        }
    }
    
    public INDArray buildActionMask(SPState state) {
        double[] mask = new double[actionSize];
        List<SPAction> legalActions = state.getLegalActions();
        
        for (SPAction action : legalActions) {
            int idx = encodeAction(action, state);
            if (idx >= 0 && idx < actionSize) {
                mask[idx] = 1.0;
            }
        }
        
        return Nd4j.create(mask).reshape(1, actionSize);
    }
    
    public INDArray createPolicyVector(List<SPAction> actions, List<Integer> visits, SPState state) {
        double[] policy = new double[actionSize];
        int totalVisits = visits.stream().mapToInt(Integer::intValue).sum();
        
        if (totalVisits == 0) {
            double prob = 1.0 / actions.size();
            for (SPAction action : actions) {
                int idx = encodeAction(action, state);
                if (idx >= 0 && idx < actionSize) {
                    policy[idx] = prob;
                }
            }
        } else {
            for (int i = 0; i < actions.size(); i++) {
                int idx = encodeAction(actions.get(i), state);
                if (idx >= 0 && idx < actionSize) {
                    policy[idx] = (double) visits.get(i) / totalVisits;
                }
            }
        }
        
        return Nd4j.create(policy).reshape(1, actionSize);
    }
    
    public SPAction decodeAction(int index, SPState state) {
        List<SPAction> legalActions = state.getLegalActions();
        
        for (SPAction action : legalActions) {
            if (encodeAction(action, state) == index) {
                return action;
            }
        }
        
        return legalActions.isEmpty() ? null : legalActions.get(0);
    }
    
    public void buildActionSpace(List<SPAction> legalActions) {
        // Legacy method - no longer needed
    }
    
    public int getActionSize() {
        return actionSize;
    }
    
    public void debugActionEncoding(SPAction action, SPState state) {
        int index = encodeAction(action, state);
        System.out.println("Action: " + action);
        System.out.println("Encoded index: " + index);
        System.out.println("Action key: " + getActionKey(action, state));
        
        if (index == -1) {
            System.out.println("WARNING: Action could not be encoded!");
        }
    }
    
    public void debugLegalActions(SPState state) {
        List<SPAction> legalActions = state.getLegalActions();
        System.out.println("\n=== LEGAL ACTIONS DEBUG ===");
        System.out.println("Total legal actions: " + legalActions.size());
        for (int i = 0; i < legalActions.size(); i++) {
            SPAction action = legalActions.get(i);
            int index = encodeAction(action, state);
            String key = getActionKey(action, state);
            System.out.println(String.format("[%d] %s -> index=%d, key=%s", 
                i, action, index, key));
        }
        System.out.println("=========================\n");
    }
}