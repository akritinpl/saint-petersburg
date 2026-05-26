import java.util.*;
import java.io.FileWriter;
import java.io.IOException;


public class MaiNeUtilityState extends SPFeature {

    private final Map<Integer, List<StateSnapshot>> playerSnapshots = new HashMap<>();

    public MaiNeUtilityState() {
        super("utility_state", "card's return on investment");
    }

    // Called each turn to track state progression
    public void recordState(SPState state) {
        for (int player = 0; player < state.numPlayers; player++) {
            playerSnapshots
                .computeIfAbsent(player, k -> new ArrayList<>())
                .add(new StateSnapshot(state, player));
        }
    }

    // Main entry point for GDL or the game framework
    @Override
    public Object getValue(SPState state) {
        Map<Integer, Map<String, Double>> utilitiesPerPlayer = computeUtilities();

        // You can return only current player's utility if needed
        // Or return the full map
        return utilitiesPerPlayer;
    }

     Map<Integer, Map<String, Double>> computeUtilities() {
        Map<Integer, Map<String, Double>> result = new HashMap<>();

        for (int player : playerSnapshots.keySet()) {
            List<StateSnapshot> snapshots = playerSnapshots.get(player);
            Map<String, Double> cardUtilities = new HashMap<>();

            for (int i = 1; i < snapshots.size(); i++) {
                StateSnapshot prev = snapshots.get(i - 1);
                StateSnapshot curr = snapshots.get(i);

                int deltaPoints = curr.points - prev.points;
                int deltaRubles = curr.rubles - prev.rubles;
                int deltaAristos = curr.uniqueAristocrats - prev.uniqueAristocrats;

                double utility = deltaPoints + 0.5 * deltaRubles + deltaAristos;

                Set<String> newCards = new HashSet<>();
                newCards.addAll(getNew(prev.workers, curr.workers));
                newCards.addAll(getNew(prev.buildings, curr.buildings));
                newCards.addAll(getNew(prev.aristocrats, curr.aristocrats));

                if (newCards.isEmpty() || utility == 0) continue;

                double perCardValue = utility / newCards.size();

                for (String card : newCards) {
                    cardUtilities.merge(card, perCardValue, Double::sum);
                }
            }

            result.put(player, cardUtilities);
        }

        return result;
    }

    private Set<String> getNew(Set<String> before, Set<String> after) {
        Set<String> diff = new HashSet<>(after);
        diff.removeAll(before);
        return diff;
    }

    public void writeCardUtilitiesToCSV(String filename) {
        Map<Integer, Map<String, Double>> utilitiesPerPlayer = computeUtilities();
    
        // Get union of all cards across players
        Set<String> allCards = new HashSet<>();
        for (Map<String, Double> playerUtils : utilitiesPerPlayer.values()) {
            allCards.addAll(playerUtils.keySet());
        }
    
        try (FileWriter writer = new FileWriter(filename)) {
            writer.write("card_name,player_0_utility,player_1_utility\n");
    
            for (String card : allCards) {
                double utilityP0 = utilitiesPerPlayer.getOrDefault(0, Collections.emptyMap()).getOrDefault(card, 0.0);
                double utilityP1 = utilitiesPerPlayer.getOrDefault(1, Collections.emptyMap()).getOrDefault(card, 0.0);
                writer.write(String.format("%s,%.4f,%.4f\n", card, utilityP0, utilityP1));
            }
    
            System.out.println("Card utilities written to: " + filename);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    
    

    // Inner class to track snapshot of each player's state
    private static class StateSnapshot {
        final int round;
        final int points;
        final int rubles;
        final int uniqueAristocrats;
        final Set<String> workers;
        final Set<String> buildings;
        final Set<String> aristocrats;

        public StateSnapshot(SPState state, int player) {
            this.round = state.round;
            this.points = state.playerPoints[player];
            this.rubles = state.playerRubles[player];
            this.uniqueAristocrats = state.getNumUniqueAristocrats(player);
            this.workers = extractNames(state.playerWorkers.get(player));
            this.buildings = extractNames(state.playerBuildings.get(player));
            this.aristocrats = extractNames(state.playerAristocrats.get(player));
        }

        private Set<String> extractNames(List<SPCard> cards) {
            Set<String> names = new HashSet<>();
            for (SPCard card : cards) {
                names.add(card.name);
            }
            return names;
        }
    }

    
}
