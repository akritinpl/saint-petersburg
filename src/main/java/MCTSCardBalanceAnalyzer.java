import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MCTSCardBalanceAnalyzer {
    
    // Stores statistics for each card
    static class CardStats {
        String cardName;
        
        // Purchase statistics (what players actively buy)
        int timesPurchased = 0;
        int gamesWhereWinnerBought = 0;
        int gamesWhereLoserBought = 0;
        double sumQValuesOnPurchase = 0.0;
        int qValueCount = 0;
        List<Integer> purchaseRounds = new ArrayList<>();
        List<String> purchasePhases = new ArrayList<>();
        List<Integer> purchasesPerGame = new ArrayList<>();
        
        public CardStats(String name) {
            this.cardName = name;
        }
        
        public int totalGamesBought() {
            return gamesWhereWinnerBought + gamesWhereLoserBought;
        }
        
        public double getWinRateWhenBought() {
            int total = totalGamesBought();
            return total > 0 ? (double) gamesWhereWinnerBought / total : 0.0;
        }
        
        public double getAvgQValue() {
            return qValueCount > 0 ? sumQValuesOnPurchase / qValueCount : 0.0;
        }
        
        public double getAvgPurchaseRound() {
            return purchaseRounds.isEmpty() ? 0.0 : 
                purchaseRounds.stream().mapToInt(Integer::intValue).average().orElse(0.0);
        }
        
        public double getAvgPurchasesPerGame() {
            return purchasesPerGame.isEmpty() ? 0.0 :
                purchasesPerGame.stream().mapToInt(Integer::intValue).average().orElse(0.0);
        }
        
        public String getMostCommonPhase() {
            if (purchasePhases.isEmpty()) return "N/A";
            
            Map<String, Integer> phaseCounts = new HashMap<>();
            for (String phase : purchasePhases) {
                phaseCounts.put(phase, phaseCounts.getOrDefault(phase, 0) + 1);
            }
            
            return phaseCounts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("N/A");
        }
    }
    
    // Represents actions in a single game
    static class GameData {
        Map<String, Integer> cardsPurchased = new HashMap<>();
        Map<String, List<Double>> cardQValues = new HashMap<>();
        Map<String, List<Integer>> cardRounds = new HashMap<>();
        Map<String, List<String>> cardPhases = new HashMap<>();
        boolean isWinner;
        
        public void addPurchase(String card, double qValue, int round, String phase) {
            cardsPurchased.put(card, cardsPurchased.getOrDefault(card, 0) + 1);
            cardQValues.computeIfAbsent(card, k -> new ArrayList<>()).add(qValue);
            cardRounds.computeIfAbsent(card, k -> new ArrayList<>()).add(round);
            cardPhases.computeIfAbsent(card, k -> new ArrayList<>()).add(phase);
        }
        
        public Set<String> getAllCardsBought() {
            return cardsPurchased.keySet();
        }
        
        public int getPurchaseCount(String card) {
            return cardsPurchased.getOrDefault(card, 0);
        }
    }
    
    static class ActionRecord {
        String phase;
        int round;
        List<String> cardsBought;
        double qValue;
        boolean isWinner;
        
        public ActionRecord() {
            cardsBought = new ArrayList<>();
        }
    }
    
    private Map<String, CardStats> cardStats = new HashMap<>();
    private List<GameData> games = new ArrayList<>();
    
    public MCTSCardBalanceAnalyzer(String csvFile) {
        List<ActionRecord> actions = parseCSV(csvFile);
        List<List<ActionRecord>> gameActions = separateIntoGames(actions);
        
        System.out.println("Parsed " + actions.size() + " actions from " + gameActions.size() + " games");
        
        processGames(gameActions);
        System.out.println("Analyzed " + cardStats.size() + " unique cards");
    }
    
    private List<ActionRecord> parseCSV(String filename) {
        List<ActionRecord> records = new ArrayList<>();
        
        try (BufferedReader br = new BufferedReader(new FileReader(filename))) {
            String header = br.readLine();
            String line;
            
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                
                String[] parts = line.split(",", -1);
                if (parts.length < 7) continue;
                
                ActionRecord record = new ActionRecord();
                record.phase = parts[0].trim();
                record.round = Integer.parseInt(parts[1].trim());
                
                // Parse cards bought - THIS IS THE KEY DATA
                if (!parts[2].isEmpty()) {
                    String[] bought = parts[2].split(";");
                    for (String card : bought) {
                        if (!card.trim().isEmpty()) {
                            record.cardsBought.add(card.trim());
                        }
                    }
                }
                
                record.qValue = Double.parseDouble(parts[4].trim());
                record.isWinner = parts[6].trim().equals("1");
                records.add(record);
            }
        } catch (IOException e) {
            System.err.println("Error reading CSV: " + e.getMessage());
            e.printStackTrace();
        }
        
        return records;
    }
    
    private List<List<ActionRecord>> separateIntoGames(List<ActionRecord> actions) {
        List<List<ActionRecord>> games = new ArrayList<>();
        List<ActionRecord> currentGame = new ArrayList<>();
        int lastRound = -1;
        
        for (ActionRecord action : actions) {
            if (lastRound > action.round && !currentGame.isEmpty()) {
                games.add(currentGame);
                currentGame = new ArrayList<>();
            }
            currentGame.add(action);
            lastRound = action.round;
        }
        
        if (!currentGame.isEmpty()) {
            games.add(currentGame);
        }
        
        return games;
    }
    
    private void processGames(List<List<ActionRecord>> gameActionsList) {
        for (List<ActionRecord> actions : gameActionsList) {
            if (actions.isEmpty()) continue;
            
            GameData game = new GameData();
            boolean isWinner = actions.get(actions.size() - 1).isWinner;
            game.isWinner = isWinner;
            
            for (ActionRecord action : actions) {
                for (String card : action.cardsBought) {
                    game.addPurchase(card, action.qValue, action.round, action.phase);
                }
            }
            
            games.add(game);
            
            for (String card : game.getAllCardsBought()) {
                CardStats stats = cardStats.computeIfAbsent(card, CardStats::new);
                
                if (isWinner) {
                    stats.gamesWhereWinnerBought++;
                } else {
                    stats.gamesWhereLoserBought++;
                }
                
                stats.purchasesPerGame.add(game.getPurchaseCount(card));
                
                List<Double> qValues = game.cardQValues.get(card);
                List<Integer> rounds = game.cardRounds.get(card);
                List<String> phases = game.cardPhases.get(card);
                
                for (int i = 0; i < qValues.size(); i++) {
                    stats.timesPurchased++;
                    stats.sumQValuesOnPurchase += qValues.get(i);
                    stats.qValueCount++;
                    stats.purchaseRounds.add(rounds.get(i));
                    stats.purchasePhases.add(phases.get(i));
                }
            }
        }
    }
    
    public void printReport() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("CARD BALANCE ANALYSIS REPORT");
        System.out.println("=".repeat(100));
        System.out.println("Total games analyzed: " + games.size());
        System.out.println("Unique cards purchased: " + cardStats.size());
        
        long winnerGames = games.stream().filter(g -> g.isWinner).count();
        System.out.printf("Overall win rate: %.1f%%\n", (double) winnerGames / games.size() * 100);
        
        // Debug: Show distribution of cards by games bought
        long cardsWithEnoughData = cardStats.values().stream()
            .filter(s -> s.totalGamesBought() >= 10).count();
        System.out.printf("Cards with 10+ games: %d\n", cardsWithEnoughData);
        
        long cardsOver65 = cardStats.values().stream()
            .filter(s -> s.totalGamesBought() >= 10 && s.getWinRateWhenBought() > 0.65).count();
        long cardsUnder35 = cardStats.values().stream()
            .filter(s -> s.totalGamesBought() >= 10 && s.getWinRateWhenBought() < 0.35).count();
        System.out.printf("Cards with >65%% win rate: %d\n", cardsOver65);
        System.out.printf("Cards with <35%% win rate: %d\n", cardsUnder35);
        
        System.out.println("\n" + "=".repeat(100));
        System.out.println("ALL CARDS SORTED BY WIN RATE (when bought)");
        System.out.println("=".repeat(100));
        System.out.printf("%-25s %10s %12s %12s %12s %12s %12s\n",
            "Card", "Win Rate", "Avg Q-Val", "Total Buys", "Games", "Avg/Game", "Avg Round");
        System.out.println("-".repeat(100));
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(b.getWinRateWhenBought(), a.getWinRateWhenBought()));
        
        for (CardStats stats : sorted) {
            if (stats.totalGamesBought() < 5) continue;
            
            System.out.printf("%-25s %9.1f%% %12.3f %12d %12d %12.1f %12.1f\n",
                truncate(stats.cardName, 25),
                stats.getWinRateWhenBought() * 100,
                stats.getAvgQValue(),
                stats.timesPurchased,
                stats.totalGamesBought(),
                stats.getAvgPurchasesPerGame(),
                stats.getAvgPurchaseRound());
        }
        
        printOverperformers();
        printUnderperformers();
        printHighQValueCards();
        printStackingAnalysis();
        printWorstPerformers(); // Show absolute worst cards
    }
    
    private void printOverperformers() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("⚠️  OVERPERFORMING CARDS (Win Rate > 65% when bought)");
        System.out.println("=".repeat(100));
        System.out.println("These cards may need NERFS to balance the game\n");
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(b.getWinRateWhenBought(), a.getWinRateWhenBought()));
        
        boolean found = false;
        for (CardStats stats : sorted) {
            if (stats.totalGamesBought() >= 10 && stats.getWinRateWhenBought() > 0.65) {
                printDetailedStats(stats);
                found = true;
            }
        }
        if (!found) {
            System.out.println("✅ No significantly overperforming cards found.");
        }
    }
    
    private void printUnderperformers() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("⚠️  UNDERPERFORMING CARDS (Win Rate < 35% when bought)");
        System.out.println("=".repeat(100));
        System.out.println("These cards may need BUFFS to be more viable\n");
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(a.getWinRateWhenBought(), b.getWinRateWhenBought()));
        
        boolean found = false;
        for (CardStats stats : sorted) {
            if (stats.totalGamesBought() >= 10 && stats.getWinRateWhenBought() < 0.35) {
                printDetailedStats(stats);
                found = true;
            }
        }
        if (!found) {
            System.out.println("✅ No significantly underperforming cards found.");
        }
    }
    
    private void printHighQValueCards() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("🎯 TOP 10 CARDS BY Q-VALUE (AI Confidence When Buying)");
        System.out.println("=".repeat(100));
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(b.getAvgQValue(), a.getAvgQValue()));
        
        for (int i = 0; i < Math.min(10, sorted.size()); i++) {
            CardStats stats = sorted.get(i);
            if (stats.timesPurchased >= 5) {
                System.out.printf("%2d. %-25s Q: %.3f | Win Rate: %5.1f%% | Bought: %4d times\n",
                    i + 1,
                    truncate(stats.cardName, 25),
                    stats.getAvgQValue(),
                    stats.getWinRateWhenBought() * 100,
                    stats.timesPurchased);
            }
        }
        
        System.out.println("\n💡 High Q-value but low win rate = AI overvalues these cards (trap cards!)");
        System.out.println("💡 Low Q-value but high win rate = Hidden gems AI doesn't appreciate");
    }
    
    private void printStackingAnalysis() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("📊 STACKING ANALYSIS (Cards bought multiple times per game)");
        System.out.println("=".repeat(100));
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(b.getAvgPurchasesPerGame(), a.getAvgPurchasesPerGame()));
        
        System.out.println("\nCards most frequently stacked:");
        for (int i = 0; i < Math.min(10, sorted.size()); i++) {
            CardStats stats = sorted.get(i);
            if (stats.totalGamesBought() >= 5 && stats.getAvgPurchasesPerGame() > 1.5) {
                System.out.printf("%-25s Avg: %.1fx per game | Win Rate: %.1f%%\n",
                    truncate(stats.cardName, 25),
                    stats.getAvgPurchasesPerGame(),
                    stats.getWinRateWhenBought() * 100);
            }
        }
        
        System.out.println("\n💡 If stacked cards have very high win rates, they may dominate through quantity");
    }
    
    private void printWorstPerformers() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("📉 BOTTOM 10 CARDS BY WIN RATE");
        System.out.println("=".repeat(100));
        System.out.println("The least favorable cards (minimum 5 games):\n");
        
        List<CardStats> sorted = new ArrayList<>(cardStats.values());
        sorted.sort((a, b) -> Double.compare(a.getWinRateWhenBought(), b.getWinRateWhenBought()));
        
        int count = 0;
        for (CardStats stats : sorted) {
            if (stats.totalGamesBought() >= 5 && count < 10) {
                System.out.printf("%2d. %-25s Win Rate: %5.1f%% | Q-Val: %.3f | Bought: %d times in %d games\n",
                    count + 1,
                    truncate(stats.cardName, 25),
                    stats.getWinRateWhenBought() * 100,
                    stats.getAvgQValue(),
                    stats.timesPurchased,
                    stats.totalGamesBought());
                count++;
            }
        }
        
        System.out.println("\n💡 Cards with win rates far below 50% may be trap purchases");
    }
    
    private void printDetailedStats(CardStats stats) {
        System.out.println(stats.cardName + ":");
        System.out.printf("  Win Rate When Bought: %.1f%% (%d wins / %d games)\n",
            stats.getWinRateWhenBought() * 100, 
            stats.gamesWhereWinnerBought, 
            stats.totalGamesBought());
        System.out.printf("  Avg Q-Value: %.3f (higher = AI values it more)\n", 
            stats.getAvgQValue());
        System.out.printf("  Total Purchases: %d times across all games\n",
            stats.timesPurchased);
        System.out.printf("  Avg Purchases Per Game: %.1f\n",
            stats.getAvgPurchasesPerGame());
        System.out.printf("  Avg Purchase Round: %.1f | Most Common Phase: %s\n",
            stats.getAvgPurchaseRound(),
            stats.getMostCommonPhase());
        System.out.println();
    }
    
    public void exportCSV(String filename) {
        try (PrintWriter pw = new PrintWriter(new FileWriter(filename))) {
            pw.println("card_name,win_rate_when_bought,avg_q_value,times_purchased," +
                      "games_bought_in,avg_purchases_per_game,avg_purchase_round," +
                      "most_common_phase,balance_score");
            
            for (CardStats stats : cardStats.values()) {
                if (stats.totalGamesBought() < 5) continue;
                
                double balanceScore = 100 - Math.abs(stats.getWinRateWhenBought() - 0.5) * 200;
                
                pw.printf("%s,%.4f,%.4f,%d,%d,%.2f,%.2f,%s,%.2f\n",
                    stats.cardName,
                    stats.getWinRateWhenBought(),
                    stats.getAvgQValue(),
                    stats.timesPurchased,
                    stats.totalGamesBought(),
                    stats.getAvgPurchasesPerGame(),
                    stats.getAvgPurchaseRound(),
                    stats.getMostCommonPhase(),
                    balanceScore);
            }
            
            System.out.println("\n✅ Exported detailed statistics to: " + filename);
        } catch (IOException e) {
            System.err.println("Error writing CSV: " + e.getMessage());
        }
    }
    
    private String truncate(String str, int maxLen) {
        return str.length() <= maxLen ? str : str.substring(0, maxLen - 3) + "...";
    }
    
    public static void main(String[] args) {
        String csvFile = args.length > 0 ? args[0] : "saint_petersburg_balance_data.csv";
        
        MCTSCardBalanceAnalyzer analyzer = new MCTSCardBalanceAnalyzer(csvFile);
        analyzer.printReport();
        analyzer.exportCSV("card_balance_report.csv");
    }
}