import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class MaiNeCardBalanceAnalyzer {
    
    public static void main(String[] args) {
        // Analyze your CSV file directly
        analyzeCSVData("MaiNe_Q_Data.csv");
    }
    
    public static void analyzeCSVData(String csvFilename) {
        List<CSVRecord> records = loadCSVRecords(csvFilename);
        Map<String, CardStats> cardStats = new HashMap<>();
        Map<String, PhaseStats> phaseStats = new HashMap<>();
        
        // Process each turn record
        for (CSVRecord record : records) {
            String cardsBought = record.cardsBoughtThisPhase;
            String cardsInLowerDeck = record.cardsInLowerDeck;
            double qValue = record.qValue;
            boolean isWinner = record.isWinner;
            String phase = record.phase;
            
            // Track phase performance
            PhaseStats phaseStat = phaseStats.computeIfAbsent(phase, k -> new PhaseStats());
            phaseStat.totalTurns++;
            phaseStat.totalQValue += qValue;
            if (isWinner) phaseStat.winningTurns++;
            
            // Parse cards bought in this phase
            if (!cardsBought.isEmpty()) {
                String[] boughtCards = cardsBought.split(";");
                for (String cardName : boughtCards) {
                    if (!cardName.equals("PASS") && !cardName.isEmpty()) {
                        CardStats stats = cardStats.computeIfAbsent(cardName, k -> new CardStats());
                        stats.totalGames++;
                        if (isWinner) stats.winsWhenBought++;
                        stats.totalQValue += qValue;
                        stats.purchaseCount++;
                        stats.phasesBought.add(phase);
                    }
                }
            }
            
            // Parse cards available in lower deck
            if (!cardsInLowerDeck.isEmpty()) {
                String[] availableCards = cardsInLowerDeck.split(";");
                for (String cardName : availableCards) {
                    if (!cardName.isEmpty()) {
                        CardStats stats = cardStats.computeIfAbsent(cardName, k -> new CardStats());
                        stats.availableCount++;
                        if (qValue > stats.highestQValueWhenAvailable) {
                            stats.highestQValueWhenAvailable = qValue;
                        }
                    }
                }
            }
        }
        
        // Calculate derived metrics
        for (CardStats stats : cardStats.values()) {
            if (stats.purchaseCount > 0) {
                stats.winRateWhenBought = (double) stats.winsWhenBought / stats.purchaseCount;
                stats.avgQValue = stats.totalQValue / stats.purchaseCount;
            }
            if (stats.availableCount > 0) {
                stats.selectionRate = (double) stats.purchaseCount / stats.availableCount;
            }
        }
        
        for (PhaseStats stats : phaseStats.values()) {
            if (stats.totalTurns > 0) {
                stats.winRate = (double) stats.winningTurns / stats.totalTurns;
                stats.avgQValue = stats.totalQValue / stats.totalTurns;
            }
        }
        
        printAnalysis(cardStats, phaseStats);
        generateRecommendations(cardStats);
    }
    
    private static List<CSVRecord> loadCSVRecords(String filename) {
        List<CSVRecord> records = new ArrayList<>();
        
        try (BufferedReader br = new BufferedReader(new FileReader(filename))) {
            String line;
            boolean firstLine = true;
            
            while ((line = br.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    continue; // Skip header
                }
                
                // Split by comma, but handle empty fields
                String[] parts = line.split(",", -1);
                
                // Expected format: phase,current_round,cards_bought_this_phase,cards_in_lower_deck,q,discard_pile,is_winner
                if (parts.length >= 7) {
                    CSVRecord record = new CSVRecord();
                    record.phase = parts[0];
                    record.currentRound = Integer.parseInt(parts[1]);
                    record.cardsBoughtThisPhase = parts[2];
                    record.cardsInLowerDeck = parts[3];
                    record.qValue = Double.parseDouble(parts[4]);
                    record.discardPile = parts[5];
                    record.isWinner = parts[6].equals("1");
                    
                    records.add(record);
                }
            }
        } catch (IOException e) {
            System.err.println("Error reading CSV: " + e.getMessage());
        } catch (NumberFormatException e) {
            System.err.println("Error parsing number: " + e.getMessage());
        }
        
        return records;
    }
    
    static class CSVRecord {
        String phase;
        int currentRound;
        String cardsBoughtThisPhase;
        String cardsInLowerDeck;
        double qValue;
        String discardPile;
        boolean isWinner;
    }
    
    static class CardStats {
        int purchaseCount = 0;
        int availableCount = 0;
        int winsWhenBought = 0;
        int totalGames = 0;
        double winRateWhenBought = 0.0;
        double totalQValue = 0.0;
        double avgQValue = 0.0;
        double selectionRate = 0.0;
        double highestQValueWhenAvailable = 0.0;
        Set<String> phasesBought = new HashSet<>();
    }
    
    static class PhaseStats {
        int totalTurns = 0;
        int winningTurns = 0;
        double winRate = 0.0;
        double totalQValue = 0.0;
        double avgQValue = 0.0;
    }
    
    private static void printAnalysis(Map<String, CardStats> cardStats, Map<String, PhaseStats> phaseStats) {
        System.out.println("=== SAINT PETERSBURG CARD BALANCE ANALYSIS ===\n");
        
        // Filter cards with sufficient data
        List<Map.Entry<String, CardStats>> cardsWithData = cardStats.entrySet().stream()
            .filter(e -> e.getValue().purchaseCount >= 3) // At least 3 purchases for significance
            .collect(Collectors.toList());
        
        System.out.println("PHASE PERFORMANCE:");
        phaseStats.entrySet().stream()
            .sorted((a, b) -> Double.compare(b.getValue().avgQValue, a.getValue().avgQValue))
            .forEach(entry -> {
                PhaseStats stats = entry.getValue();
                System.out.printf("  %-12s: Q=%.3f, Win Rate=%.1f%%, Turns=%d%n",
                    entry.getKey(), stats.avgQValue, stats.winRate * 100, stats.totalTurns);
            });
        
        System.out.println("\nTOP 10 MOST FAVORABLE CARDS:");
        cardsWithData.stream()
            .sorted((a, b) -> Double.compare(b.getValue().winRateWhenBought, a.getValue().winRateWhenBought))
            .limit(10)
            .forEach(entry -> {
                CardStats stats = entry.getValue();
                System.out.printf("  %-25s: %.1f%% win rate, Q=%.3f, %d purchases, %.1f%% selected%n",
                    entry.getKey(), stats.winRateWhenBought * 100, stats.avgQValue,
                    stats.purchaseCount, stats.selectionRate * 100);
            });
        
        System.out.println("\nTOP 10 HIGHEST Q-VALUE CARDS:");
        cardsWithData.stream()
            .sorted((a, b) -> Double.compare(b.getValue().avgQValue, a.getValue().avgQValue))
            .limit(10)
            .forEach(entry -> {
                CardStats stats = entry.getValue();
                System.out.printf("  %-25s: Q=%.3f, %.1f%% win rate, %d purchases%n",
                    entry.getKey(), stats.avgQValue, stats.winRateWhenBought * 100, stats.purchaseCount);
            });
        
        System.out.println("\nWORST 10 CARDS:");
        cardsWithData.stream()
            .sorted((a, b) -> Double.compare(a.getValue().winRateWhenBought, b.getValue().winRateWhenBought))
            .limit(10)
            .forEach(entry -> {
                CardStats stats = entry.getValue();
                System.out.printf("  %-25s: %.1f%% win rate, Q=%.3f, %d purchases%n",
                    entry.getKey(), stats.winRateWhenBought * 100, stats.avgQValue, stats.purchaseCount);
            });
        
        System.out.println("\nUNDERUTILIZED CARDS (Low Selection Rate):");
        cardStats.entrySet().stream()
            .filter(e -> e.getValue().availableCount >= 10 && e.getValue().selectionRate < 0.3)
            .sorted((a, b) -> Double.compare(a.getValue().selectionRate, b.getValue().selectionRate))
            .limit(10)
            .forEach(entry -> {
                CardStats stats = entry.getValue();
                System.out.printf("  %-25s: %.1f%% selected (%d/%d opportunities), Q=%.3f when available%n",
                    entry.getKey(), stats.selectionRate * 100, stats.purchaseCount, 
                    stats.availableCount, stats.highestQValueWhenAvailable);
            });
    }
    
    private static void generateRecommendations(Map<String, CardStats> cardStats) {
        System.out.println("\n=== BALANCE RECOMMENDATIONS ===");
        
        // Find most favorable card
        Map.Entry<String, CardStats> bestCard = cardStats.entrySet().stream()
            .filter(e -> e.getValue().purchaseCount >= 5)
            .max((a, b) -> {
                // Combined score: 60% win rate + 40% Q-value
                double scoreA = 0.6 * a.getValue().winRateWhenBought + 0.4 * a.getValue().avgQValue;
                double scoreB = 0.6 * b.getValue().winRateWhenBought + 0.4 * b.getValue().avgQValue;
                return Double.compare(scoreA, scoreB);
            })
            .orElse(null);
        
        // Find least favorable card  
        Map.Entry<String, CardStats> worstCard = cardStats.entrySet().stream()
            .filter(e -> e.getValue().purchaseCount >= 3)
            .min((a, b) -> {
                double scoreA = 0.6 * a.getValue().winRateWhenBought + 0.4 * a.getValue().avgQValue;
                double scoreB = 0.6 * b.getValue().winRateWhenBought + 0.4 * b.getValue().avgQValue;
                return Double.compare(scoreA, scoreB);
            })
            .orElse(null);
        
        if (bestCard != null) {
            CardStats stats = bestCard.getValue();
            System.out.println("\nMOST FAVORABLE CARD: " + bestCard.getKey());
            System.out.printf("SUPPORTING DATA:%n");
            System.out.printf("  • Win rate when purchased: %.1f%% (%d wins / %d purchases)%n", 
                stats.winRateWhenBought * 100, stats.winsWhenBought, stats.purchaseCount);
            System.out.printf("  • Average Q-value: %.3f (AI strongly values this card)%n", stats.avgQValue);
            System.out.printf("  • Selection rate: %.1f%% (bought when available)%n", stats.selectionRate * 100);
            System.out.printf("  • Purchased in phases: %s%n", String.join(", ", stats.phasesBought));
            
            if (stats.winRateWhenBought > 0.6) {
                System.out.println("  → CONSIDER NERF: This card may be too powerful");
            }
        }
        
        if (worstCard != null) {
            CardStats stats = worstCard.getValue();
            System.out.println("\nLEAST FAVORABLE CARD: " + worstCard.getKey());
            System.out.printf("SUPPORTING DATA:%n");
            System.out.printf("  • Win rate when purchased: %.1f%% (%d wins / %d purchases)%n",
                stats.winRateWhenBought * 100, stats.winsWhenBought, stats.purchaseCount);
            System.out.printf("  • Average Q-value: %.3f (AI doesn't value this card)%n", stats.avgQValue);
            System.out.printf("  • Selection rate: %.1f%% (often passed over)%n", stats.selectionRate * 100);
            
            if (stats.winRateWhenBought < 0.2) {
                System.out.println("  → CONSIDER BUFF: This card may be underpowered");
            }
        }
    }
}