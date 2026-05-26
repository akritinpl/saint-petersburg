import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import smile.classification.LogisticRegression;

public class MaiNeStateFeaturesLR {
    String modelFilename = "MaiNeStateFeaturesLR.model";
    ArrayList<SPFeature> features;
    LogisticRegression.Binomial model;
    
    // private UtilityPredictor utilityPredictor;
    private MaiNeRoundsRemaining roundsPredictor;

    
    public ArrayList<Object> getFeatureValues(SPState state) {
        ArrayList<Object> values = new ArrayList<>();
        for (SPFeature feature : features) {
            values.add(feature.getValue(state));
        }
        return values;
    }

    public MaiNeStateFeaturesLR() {
        features = new ArrayList<>();
        
    // // Initialize utility predictor

    //     try {
    //         utilityPredictor = new UtilityPredictor();
    //         utilityPredictor.loadData("utilities_per_card.csv", 0); // Load player 0 utilities
    //     } catch (IOException e) {
    //         System.err.println("Warning: Could not load utility predictor: " + e.getMessage());
    //         utilityPredictor = null;
    //     }

	// Existing features
        features.add(new SPFeatureMinDeckSize());
        features.add(new SPFeaturePoints());
        features.add(new SPFeatureInteractionTerm(new SPFeaturePoints(), new SPFeatureMinDeckSize()));
        features.add(new SPFeaturePointsDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeaturePointsDiff(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureRubles());
        features.add(new SPFeatureInteractionTerm(new SPFeatureRubles(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureRublesDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeatureRublesDiff(), new SPFeatureMinDeckSize()));
        features.add(new SPFeaturePointsRoundGain());
        features.add(new SPFeatureInteractionTerm(new SPFeaturePointsRoundGain(), new SPFeatureMinDeckSize()));
        features.add(new SPFeaturePointsRoundGainDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeaturePointsRoundGainDiff(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureRublesRoundGain());
        features.add(new SPFeatureInteractionTerm(new SPFeatureRublesRoundGain(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureRublesRoundGainDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeatureRublesRoundGainDiff(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureUniqueAristocrats());
        features.add(new SPFeatureInteractionTerm(new SPFeatureUniqueAristocrats(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureUniqueAristocratsDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeatureUniqueAristocratsDiff(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureCardsInHand());
        features.add(new SPFeatureInteractionTerm(new SPFeatureCardsInHand(), new SPFeatureMinDeckSize()));
        features.add(new SPFeatureCardsInHandDiff());
        features.add(new SPFeatureInteractionTerm(new SPFeatureCardsInHandDiff(), new SPFeatureMinDeckSize()));
        //features.add(new SPFeatureInteractionTerm(new SPFeatureRoundsPrediction(roundsPredictor), new SPFeaturePointsDiff()));

	    // // Card Utility Features
	    // features.add(new SPFeatureHandUtility(utilityPredictor));
        // features.add(new SPFeatureHandUtilityDiff(utilityPredictor));
        // features.add(new SPFeaturePlayedCardsUtility(utilityPredictor));
        // features.add(new SPFeaturePlayedCardsUtilityDiff(utilityPredictor));
        // features.add(new SPFeatureTotalUtility(utilityPredictor));
        // features.add(new SPFeatureTotalUtilityDiff(utilityPredictor));

	    // Initialize rounds predictor
        this.roundsPredictor = new MaiNeRoundsRemaining();

        // Add rounds prediction as a feature
        features.add(new SPFeatureRoundsPrediction(roundsPredictor));

        initializeModel();
    }

    private void initializeModel() {
        if (!java.nio.file.Files.exists(java.nio.file.Paths.get(modelFilename))) {
            System.out.println("Model file does not exist. Generating model...");
            learnModel();
        }
        try (java.io.ObjectInputStream ois = new java.io.ObjectInputStream(new java.io.FileInputStream(modelFilename))) {
            model = (LogisticRegression.Binomial) ois.readObject();
        } catch (IOException | ClassNotFoundException e) {
            e.printStackTrace();
        }
    }

    public String getCSVHeader() {
        StringBuilder header = new StringBuilder();
        for (SPFeature feature : features) {
            header.append(feature.getName()).append(",");
        }
        header.append("is_winner");
        return header.toString();
    }

    public String getCSVRow(SPState state, boolean[] isWinner) {
        int currentPlayerIndex = state.playerTurn;
        int winnerVal = isWinner[currentPlayerIndex] ? 1 : 0;
        StringBuilder row = new StringBuilder();
        for (SPFeature feature : features) {
            row.append(feature.getValue(state)).append(",");
        	System.out.println(row);

        }
        row.append(winnerVal);
        return row.toString();
    }

    public String getCSVRows(SPGameTranscript transcript) {
        StringBuilder rows = new StringBuilder();
        boolean[] isWinner = transcript.getWinners();
        for (SPState state : transcript.getStates()) {
            rows.append(getCSVRow(state, isWinner)).append("\n");
        }
        return rows.toString();
    }

    public void generateCSVData(String filename, int numGames) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
            writer.println(getCSVHeader());
            for (int i = 0; i < numGames; i++) {
                SPGameTranscript transcript = SPSimulateGame.simulateGame(new SPPlayerFlatMC(), new SPPlayerFlatMC());
                writer.print(getCSVRows(transcript));
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void learnModel() {
        // This method assumes that the logistic regression model has not been created and saved yet.
        // It generates training data by simulating games and saves it to a CSV file.
        // Then it uses logistic regression to learn a model and saves it to a file.

        String trainingDataFile = "SPTrainingData.csv";
        // int numGames = 1000; // Number of games to simulate for training data
        // generateCSVData(trainingDataFile, numGames);

        // Load the training data from the CSV file into a Smile dataset (Anh code)
        List<double[]> values = new ArrayList<>();
        List<Integer> labels = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(trainingDataFile))) {
            String line = br.readLine(); 
            while ((line = br.readLine()) != null) {
                String[] parts = line.split(",");
                double[] row = new double[parts.length - 1];
                for (int i = 0; i < row.length; i++) {
                    row[i] = Double.parseDouble(parts[i]);
                }
                values.add(row);
                labels.add(Integer.parseInt(parts[parts.length - 1]));
            }
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        double[][] X = values.toArray(new double[0][]);
        int[] y = labels.stream().mapToInt(i -> i).toArray();

        int nSamples  = X.length;
        int nFeatures = (nSamples == 0 ? 0 : X[0].length);

        // Defensive checks
        if (nSamples == 0 || nFeatures == 0 || y.length != nSamples) {
            throw new IllegalArgumentException("Bad shapes: X=" + nSamples + "x" + nFeatures + ", y.length=" + y.length);
        }

        // Perform logistic regression using the Smile library
        LogisticRegression.Binomial model = LogisticRegression.binomial(X, y);

        // Save the model to a file using an ObjectOutputStream
        try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(new java.io.FileOutputStream(modelFilename))) {
            oos.writeObject(model);
        } catch (IOException e) {
            e.printStackTrace();
        }

        // Print the model coefficients along with their feature names
        System.out.println("Model coefficients:");
        System.out.println(features.size() + " features");
        System.out.println(model.coefficients().length + " coefficients");
        System.out.printf("%.4f\tIntercept%n", model.coefficients()[0]);
        for (int i = 0; i < model.coefficients().length - 1; i++) {
            System.out.printf("%.4f\t%s%n", model.coefficients()[i + 1], features.get(i).getName());
        }

        // Delete the training data file after learning the model
        // java.nio.file.Path path = java.nio.file.Paths.get(trainingDataFile);
        // try {
        //     java.nio.file.Files.delete(path);
        // } catch (IOException e) {
        //     e.printStackTrace();
        // }
    }

    public double predict(SPState state) {
        // Create a double array for the feature values
        double[] featureValues = new double[features.size()];

        //System.out.println("Number of features: " + features.size()); // Log number of features
        for (int i = 0; i < features.size(); i++) {
            Object value = features.get(i).getValue(state);
            featureValues[i] = (value instanceof Number) ? ((Number) value).doubleValue() : 0.0;
        }

        
        // System.out.println("Feature values size during prediction: " + featureValues.length);

        // Use the logistic regression model to predict the probability of winning
        return model.score(featureValues);
    }
    
	// ** Features **

	// Rounds remaining features
    
    // current_round - current round number
    class SPFeatureCurrentRound extends SPFeature {
        public SPFeatureCurrentRound() {
            super("current_round", "current round number");
        }

        public Object getValue(SPState state) {
            return state.round;
        }
    }

    // current_phase - current phase number
    class SPFeatureCurrentPhase extends SPFeature {
        public SPFeatureCurrentPhase() {
            super("current_phase", "current phase number");
        }

        public Object getValue(SPState state) {
            return state.phase;
        }
    }

    // cards_in_deck_# – number of cards remaining in phase # deck
    class SPFeatureCardsInDeck extends SPFeature {
        private int phase;

        public SPFeatureCardsInDeck(int phase) {
            super("cards_in_deck_" + phase, "number of cards remaining in phase " + phase + " deck");
            this.phase = phase;
        }

        public Object getValue(SPState state) {
            if (phase == 0) {
                return state.workerDeck.size();
            } else if (phase == 1) {
                return state.buildingDeck.size();
            } else if (phase == 2) {
                return state.aristocratDeck.size();
            } else {
                return state.tradingDeck.size();
            }
        }
    }       

    // points_phase_#_player_# - points of player # in phase #
    class SPFeaturePointsPerPhase extends SPFeature {
        private int phase;
        private int player;

        public SPFeaturePointsPerPhase(int phase, int player) {
            super("points_phase_" + phase + "_player_" + player, "points of player " + player + " in phase " + phase);
            this.phase = phase;
            this.player = player;
        }

        public Object getValue(SPState state) {
            ArrayList<SPCard> cards;
            if (phase == 0) {
                cards = state.playerWorkers.get(player);
            } else if (phase == 1) {
                cards = state.playerBuildings.get(player);
            } else {
                cards = state.playerAristocrats.get(player);
            }
            return cards.stream().mapToInt(card -> card.points).sum();
        }
    }

    // rubles_phase_#_player_# - rubles of player # in phase #
    class SPFeatureRublesPerPhase extends SPFeature {
        private int phase;
        private int player;

        public SPFeatureRublesPerPhase(int phase, int player) {
            super("rubles_phase_" + phase + "_player_" + player, "rubles of player " + player + " in phase " + phase);
            this.phase = phase;
            this.player = player;
        }

        public Object getValue(SPState state) {
            ArrayList<SPCard> cards;
            if (phase == 0) {
                cards = state.playerWorkers.get(player);
            } else if (phase == 1) {
                cards = state.playerBuildings.get(player);
            } else {
                cards = state.playerAristocrats.get(player);
            }
            return cards.stream().mapToInt(card -> card.rubles).sum();
        }
    }

    // cards_in_hand_# – number of cards in hand of player #
    class SPFeatureCardsInHandN extends SPFeature {
        private int playerIndex;

        public SPFeatureCardsInHandN(int playerIndex) {
            super("cards_in_hand_" + playerIndex, "number of cards in hand of player " + playerIndex);
            this.playerIndex = playerIndex;
        }

        public Object getValue(SPState state) {
            return state.playerHands.get(playerIndex).size();
        }
    }

    // player_#_rubles – rubles (money) of player #
    class SPFeaturePlayerNRubles extends SPFeature {
        private int playerIndex;

        public SPFeaturePlayerNRubles(int playerIndex) {
            super("player_" + playerIndex + "_rubles", "rubles (money) of player " + playerIndex);
            this.playerIndex = playerIndex;
        }

        public Object getValue(SPState state) {
            return state.playerRubles[playerIndex];
        }
    }

    // player_#_points – points of player #
    class SPFeaturePlayerNPoints extends SPFeature {
        private int playerIndex;

        public SPFeaturePlayerNPoints(int playerIndex) {
            super("player_" + playerIndex + "_points", "points of player " + playerIndex);
            this.playerIndex = playerIndex;
        }

        public Object getValue(SPState state) {
            return state.playerPoints[playerIndex];
        }
    }

    // player_#_unique_aristocrat_points – points of unique aristocrats of the current player
    class SPFeatureUniqueAristocratPoints extends SPFeature {
        private int playerIndex;

        public SPFeatureUniqueAristocratPoints(int playerIndex) {
            super("player_" + playerIndex + "_unique_aristocrat_points", "points of unique aristocrats of player " + playerIndex);
            this.playerIndex = playerIndex;
        }

        public Object getValue(SPState state) {
            int uniqueAristocrats = state.playerAristocrats.get(playerIndex).stream().distinct().mapToInt(card -> card.points).sum();
            return (uniqueAristocrats * (uniqueAristocrats + 1) / 2);
        }
    }

    // player_#_duplicate_aristocrats – number of duplicate aristocrats of the current player
    class SPFeatureDuplicateAristocrats extends SPFeature {
        private int playerIndex;

        public SPFeatureDuplicateAristocrats(int playerIndex) {
            super("player_" + playerIndex + "_duplicate_aristocrats", "number of duplicate aristocrats of player " + playerIndex);
            this.playerIndex = playerIndex;
        }

        public Object getValue(SPState state) {
            Set<SPCard> uniqueAristocrats = new HashSet<>(state.playerAristocrats.get(playerIndex));
            return state.playerAristocrats.get(playerIndex).size() - uniqueAristocrats.size();
        }
    }

    // cards_offered_top – number of cards offered on the top of the deck
    class SPFeatureCardsOfferedTop extends SPFeature {
        public SPFeatureCardsOfferedTop() {
            super("cards_offered_top", "number of cards offered on the top of the deck");
        }

        public Object getValue(SPState state) {
            return state.upperCardRow.size();
        }
    }

    // cards_offered_bottom – number of cards offered on the bottom of the deck
    class SPFeatureCardsOfferedBottom extends SPFeature {
        public SPFeatureCardsOfferedBottom() {
            super("cards_offered_bottom", "number of cards offered on the bottom of the deck");
        }

        public Object getValue(SPState state) {
            return state.lowerCardRow.size();
        }
    }
	
     // ========== NEW UTILITY-BASED FEATURES ==========

    // // Utility of cards in hand
    // class SPFeatureHandUtility extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeatureHandUtility(UtilityPredictor predictor) {
    //         super("hand_utility", "total utility of cards in current player's hand");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         double totalUtility = 0.0;
    //         for (SPCard card : state.playerHands.get(state.playerTurn)) {
    //             try {
    //                 totalUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Card not found in predictor, skip it
    //             }
    //         }
    //         return totalUtility;
    //     }
    // }

    // // Utility difference of cards in hand
    // class SPFeatureHandUtilityDiff extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeatureHandUtilityDiff(UtilityPredictor predictor) {
    //         super("hand_utility_diff", "utility difference of cards in hand between current player and opponent");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         double currentUtility = 0.0;
    //         double opponentUtility = 0.0;
            
    //         // Current player hand utility
    //         for (SPCard card : state.playerHands.get(state.playerTurn)) {
    //             try {
    //                 currentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         // Opponent hand utility
    //         for (SPCard card : state.playerHands.get(1 - state.playerTurn)) {
    //             try {
    //                 opponentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         return currentUtility - opponentUtility;
    //     }
    // }

    // // Utility of played cards (workers, buildings, aristocrats)
    // class SPFeaturePlayedCardsUtility extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeaturePlayedCardsUtility(UtilityPredictor predictor) {
    //         super("played_cards_utility", "total utility of cards played by current player");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         double totalUtility = 0.0;
            
    //         // Workers
    //         for (SPCard card : state.playerWorkers.get(state.playerTurn)) {
    //             try {
    //                 totalUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         // Buildings
    //         for (SPCard card : state.playerBuildings.get(state.playerTurn)) {
    //             try {
    //                 totalUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         // Aristocrats
    //         for (SPCard card : state.playerAristocrats.get(state.playerTurn)) {
    //             try {
    //                 totalUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         return totalUtility;
    //     }
    // }

    // // Utility difference of played cards
    // class SPFeaturePlayedCardsUtilityDiff extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeaturePlayedCardsUtilityDiff(UtilityPredictor predictor) {
    //         super("played_cards_utility_diff", "utility difference of played cards between current player and opponent");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         double currentUtility = 0.0;
    //         double opponentUtility = 0.0;
            
    //         // Current player played cards utility
    //         for (SPCard card : state.playerWorkers.get(state.playerTurn)) {
    //             try {
    //                 currentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
    //         for (SPCard card : state.playerBuildings.get(state.playerTurn)) {
    //             try {
    //                 currentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
    //         for (SPCard card : state.playerAristocrats.get(state.playerTurn)) {
    //             try {
    //                 currentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         // Opponent played cards utility
    //         for (SPCard card : state.playerWorkers.get(1 - state.playerTurn)) {
    //             try {
    //                 opponentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
    //         for (SPCard card : state.playerBuildings.get(1 - state.playerTurn)) {
    //             try {
    //                 opponentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
    //         for (SPCard card : state.playerAristocrats.get(1 - state.playerTurn)) {
    //             try {
    //                 opponentUtility += predictor.predictUtility(card.name);
    //             } catch (Exception e) {
    //                 // Skip card
    //             }
    //         }
            
    //         return currentUtility - opponentUtility;
    //     }
    // }

    // // Total utility (hand + played cards)
    // class SPFeatureTotalUtility extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeatureTotalUtility(UtilityPredictor predictor) {
    //         super("total_utility", "total utility of all cards owned by current player");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         SPFeatureHandUtility handUtil = new SPFeatureHandUtility(predictor);
    //         SPFeaturePlayedCardsUtility playedUtil = new SPFeaturePlayedCardsUtility(predictor);
            
    //         double handUtility = ((Number) handUtil.getValue(state)).doubleValue();
    //         double playedUtility = ((Number) playedUtil.getValue(state)).doubleValue();
            
    //         return handUtility + playedUtility;
    //     }
    // }

    // // Total utility difference
    // class SPFeatureTotalUtilityDiff extends SPFeature {
    //     private UtilityPredictor predictor;
        
    //     public SPFeatureTotalUtilityDiff(UtilityPredictor predictor) {
    //         super("total_utility_diff", "total utility difference between current player and opponent");
    //         this.predictor = predictor;
    //     }

    //     public Object getValue(SPState state) {
    //         if (predictor == null) return 0.0;
            
    //         SPFeatureHandUtilityDiff handUtilDiff = new SPFeatureHandUtilityDiff(predictor);
    //         SPFeaturePlayedCardsUtilityDiff playedUtilDiff = new SPFeaturePlayedCardsUtilityDiff(predictor);
            
    //         double handUtilityDiff = ((Number) handUtilDiff.getValue(state)).doubleValue();
    //         double playedUtilityDiff = ((Number) playedUtilDiff.getValue(state)).doubleValue();
            
    //         return handUtilityDiff + playedUtilityDiff;
    //     }
    // }

    // ... (keep all your existing feature classes: SPFeatureMinDeckSize, SPFeaturePoints, etc.)

    // Your existing feature classes here (min_deck_size, points, points_diff, etc.)
    class SPFeatureMinDeckSize extends SPFeature {
        public SPFeatureMinDeckSize() {
            super("min_deck_size", "the number of cards in the smallest phase deck");
        }
        public Object getValue(SPState state) {
            int minDeckSize = Integer.MAX_VALUE;
            minDeckSize = Math.min(minDeckSize, state.workerDeck.size());
            minDeckSize = Math.min(minDeckSize, state.buildingDeck.size());
            minDeckSize = Math.min(minDeckSize, state.aristocratDeck.size());
            minDeckSize = Math.min(minDeckSize, state.tradingDeck.size());
            return minDeckSize;
        }
    }

    // points – current player points
    class SPFeaturePoints extends SPFeature {
        public SPFeaturePoints() {
            super("points", "current player points");
        }

        public Object getValue(SPState state) {
            return state.playerPoints[state.playerTurn];
        }
    }

    // points_diff – current player points relative to the opponent (assumes two players)
    class SPFeaturePointsDiff extends SPFeature {
        public SPFeaturePointsDiff() {
            super("points_diff", "current player points relative to the opponent");
        }

        public Object getValue(SPState state) {
            return state.playerPoints[state.playerTurn] - state.playerPoints[1 - state.playerTurn];
        }
    }

    // rubles – current player rubles (money)
    class SPFeatureRubles extends SPFeature {
        public SPFeatureRubles() {
            super("rubles", "current player rubles (money)");
        }

        public Object getValue(SPState state) {
            return state.playerRubles[state.playerTurn];
        }
    }

    // rubles_diff – current player rubles (money) relative to the opponent
    class SPFeatureRublesDiff extends SPFeature {
        public SPFeatureRublesDiff() {
            super("rubles_diff", "current player rubles (money) relative to the opponent");
        }

        public Object getValue(SPState state) {
            return state.playerRubles[state.playerTurn] - state.playerRubles[1 - state.playerTurn];
        }
    }

    // points_round_gain – the number of points the current player is gaining per round
    class SPFeaturePointsRoundGain extends SPFeature {
        public SPFeaturePointsRoundGain() {
            super("points_round_gain", "the number of points the current player is gaining per round");
        }

        public Object getValue(SPState state) {
            int pointsPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.points).sum();
            return pointsPerRound;
        }
    }

    // points_round_gain_diff – the number of points the current player is gaining per round relative to the opponent
    class SPFeaturePointsRoundGainDiff extends SPFeature {
        public SPFeaturePointsRoundGainDiff() {
            super("points_round_gain_diff", "the number of points the current player is gaining per round relative to the opponent");
        }

        public Object getValue(SPState state) {
            int pointsPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.points).sum();
            int opponentPointsPerRound = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum()
                    + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum();
            return pointsPerRound - opponentPointsPerRound;
        }
    }

    // rubles_round_gain – the number of rubles the current player is gaining per round
    class SPFeatureRublesRoundGain extends SPFeature {
        public SPFeatureRublesRoundGain() {
            super("rubles_round_gain", "the number of rubles the current player is gaining per round");
        }

        public Object getValue(SPState state) {
            int rublesPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
            return rublesPerRound;
        }
    }

    // rubles_round_gain_diff – the number of rubles the current player is gaining per round relative to the opponent
    class SPFeatureRublesRoundGainDiff extends SPFeature {
        public SPFeatureRublesRoundGainDiff() {
            super("rubles_round_gain_diff", "the number of rubles the current player is gaining per round relative to the opponent");
        }

        public Object getValue(SPState state) {
            int rublesPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
            int opponentRublesPerRound = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
                    + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
            return rublesPerRound - opponentRublesPerRound;
        }
    }

    // unique_aristocrats – the number of unique aristocrats of the current player
    class SPFeatureUniqueAristocrats extends SPFeature {
        public SPFeatureUniqueAristocrats() {
            super("unique_aristocrats", "the number of unique aristocrats of the current player");
        }

        public Object getValue(SPState state) {
            return state.playerAristocrats.get(state.playerTurn).stream().distinct().count();
        }
    }

    // unique_aristocrats_diff – the number of unique aristocrats of the current player relative to the opponent
    class SPFeatureUniqueAristocratsDiff extends SPFeature {
        public SPFeatureUniqueAristocratsDiff() {
            super("unique_aristocrats_diff", "the number of unique aristocrats of the current player relative to the opponent");
        }

        public Object getValue(SPState state) {
            long uniqueAristocrats = state.playerAristocrats.get(state.playerTurn).stream().distinct().count();
            long opponentUniqueAristocrats = state.playerAristocrats.get(1 - state.playerTurn).stream().distinct().count();
            return uniqueAristocrats - opponentUniqueAristocrats;
        }
    }

    // cards_in_hand – the number of cards in the current player hand
    class SPFeatureCardsInHand extends SPFeature {
        public SPFeatureCardsInHand() {
            super("cards_in_hand", "the number of cards in the current player hand");
        }

        public Object getValue(SPState state) {
            return state.playerHands.get(state.playerTurn).size();
        }
    }

    // cards_in_hand_diff – the number of cards in the current player hand relative to the opponent
    class SPFeatureCardsInHandDiff extends SPFeature {
        public SPFeatureCardsInHandDiff() {
            super("cards_in_hand_diff", "the number of cards in the current player hand relative to the opponent");
        }

        public Object getValue(SPState state) {
            int cardsInHand = state.playerHands.get(state.playerTurn).size();
            int opponentCardsInHand = state.playerHands.get(1 - state.playerTurn).size();
            return cardsInHand - opponentCardsInHand;
        }   
    }

    // New feature class that uses the rounds predictor
    class SPFeatureRoundsPrediction extends SPFeature {
        private MaiNeRoundsRemaining predictor;
        
        public SPFeatureRoundsPrediction(MaiNeRoundsRemaining predictor) {
            super("predicted_rounds_remaining", "Neural network prediction of rounds remaining");
            this.predictor = predictor;
        }
        
        public Object getValue(SPState state) {
            return predictor.predictRoundsRemaining(state);
        }
    }

    public static void main(String[] args) {
        new MaiNeStateFeaturesLR();
    }

}