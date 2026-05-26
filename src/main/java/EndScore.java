// import java.io.BufferedReader;
// import java.io.FileNotFoundException;
// import java.io.FileReader;
// import java.io.FileWriter;
// import java.io.IOException;
// import java.io.PrintWriter;
// import java.util.ArrayList;
// import java.util.HashSet;
// import java.util.List;
// import java.util.Set;

// import org.deeplearning4j.datasets.iterator.utilty.ListDataSetIterator;
// import org.deeplearning4j.earlystopping.scorecalc.DataSetLossCalculator;
// import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
// import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
// import org.deeplearning4j.nn.conf.layers.DenseLayer;
// import org.deeplearning4j.nn.conf.layers.OutputLayer;
// import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
// import org.deeplearning4j.nn.weights.WeightInit;
// import org.deeplearning4j.util.ModelSerializer;
// import org.nd4j.linalg.activations.Activation;
// import org.nd4j.linalg.api.ndarray.INDArray;
// import org.nd4j.linalg.dataset.DataSet;
// import org.nd4j.linalg.dataset.api.iterator.DataSetIterator;
// import org.nd4j.linalg.factory.Nd4j;
// import org.nd4j.linalg.learning.config.Adam;
// import org.nd4j.linalg.lossfunctions.LossFunctions;

// public class EndScore {
//     String modelFilename = "EndScore.model";
//     private MultiLayerNetwork model;
//     ArrayList<SPFeature> features;

//     public ArrayList<Object> getFeatureValues(SPState state) {
//         ArrayList<Object> values = new ArrayList<>();
//         for (SPFeature feature : features) {
//             values.add(feature.getValue(state));
//         }
//         return values;
//     }

//     public EndScore() {
//         features = new ArrayList<>();
//         features.add(new SPFeatureCurrentRound());
//         features.add(new SPFeatureCurrentPhase());
//         for (int phase = 0; phase < 4; phase++) {
//             features.add(new SPFeatureCardsInDeck(phase));
//             if (phase < 3) 
//                 for (int player = 0; player < 2; player++) {
//                     features.add(new SPFeaturePointsPerPhase(phase, player));
//                     features.add(new SPFeatureRublesPerPhase(phase, player));
//                 }
//         }
//         features.add(new SPFeatureMinDeckSize());
//         for (int player = 0; player < 2; player++) {
//             features.add(new SPFeaturePlayerNPoints(player));
//             features.add(new SPFeaturePlayerNRubles(player));
//             features.add(new SPFeatureUniqueAristocratPoints(player));
//             features.add(new SPFeatureDuplicateAristocrats(player));
//             features.add(new SPFeatureCardsInHandN(player));
//         };
//         features.add(new SPFeatureCardsOfferedTop());
//         features.add(new SPFeatureCardsOfferedBottom());

//         // generate CSV play data
//         //generateCSVData("end_score.csv", 1000);

//         initializeModel();
//     }

//     private void initializeModel() {
//         if (!java.nio.file.Files.exists(java.nio.file.Paths.get(modelFilename))) {
//             System.out.println("Model file does not exist. Generating model...");
//             learnModel();
//         }

//         try {
//             model = ModelSerializer.restoreMultiLayerNetwork(new java.io.File(modelFilename));
//             System.out.println("Model loaded from " + modelFilename);
//             System.out.println(model.summary());
//         } catch (IOException e) {
//             e.printStackTrace();
//         }

//         // try (java.io.ObjectInputStream ois = new java.io.ObjectInputStream(new java.io.FileInputStream(modelFilename))) {
//         //     model = (MultiLayerNetwork) ois.readObject();
//         //     System.out.println("Model loaded from " + modelFilename);
//         //     System.out.println(model.summary());
//         // } catch (IOException | ClassNotFoundException e) {
//         //     e.printStackTrace();
//         // }
//     }

//     public String getCSVHeader() {
//         StringBuilder header = new StringBuilder();
//         for (SPFeature feature : features) {
//             header.append(feature.getName()).append(",");
//         }
//         header.append("end_score_diff"); 
//         return header.toString();
//     }

//     public String getCSVRow(SPState state, int player1EndScore, int player2EndScore) {
//         int endScoreDiff = player1EndScore - player2EndScore; 
//         StringBuilder row = new StringBuilder();
//         for (SPFeature feature : features) {
//             row.append(feature.getValue(state)).append(",");
//         }
//         row.append(endScoreDiff);
//         return row.toString();
//     }

//     public String getCSVRows(SPGameTranscript transcript) {
//         StringBuilder rows = new StringBuilder();
//         int player1EndScore = transcript.states.getLast();
//         for (SPState state : transcript.getStates()) {
//             rows.append(getCSVRow(state, totalRounds)).append("\n");
//         }
//         return rows.toString();
//     }

//     public void generateCSVData(String filename, int numGames) {
//         try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
//             writer.println(getCSVHeader());
//             SPPlayerFlatMC player1 = new SPPlayerFlatMC();
//             player1.numSimulationsPerAction = 100;
//             //player1.playoutTerminationDepth = 2;
//             MaiNePlayer player2 = new MaiNePlayer();
//             player2.numSimulationsPerAction = 100;
//             //player2.playoutTerminationDepth = 2;

//             long startTime = System.currentTimeMillis();
//             for (int i = 0; i < numGames; i++) {
//                 SPGameTranscript transcript = SPSimulateGame.simulateGame(player1, player2);
//                 writer.print(getCSVRows(transcript));
//             }
//             long endTime = System.currentTimeMillis();
//             System.out.println("Generated " + numGames + " games in " + (endTime - startTime) / 1000.0 + " seconds.");
//         } catch (IOException e) {
//             e.printStackTrace();
//         }
//     }

//     public void learnModel() {
//         // This method assumes that the logistic regression model has not been created and saved yet.
//         // It generates training data by simulating games and saves it to a CSV file.
//         // Then it uses logistic regression to learn a model and saves it to a file.

//         String trainingDataFile = "SPTrainingData.csv";
//         int numGames = 5000; // Number of games to simulate for training data
//         generateCSVData(trainingDataFile, numGames);

//         // Load the training data from the CSV file into a Smile dataset (Anh code)
//         List<double[]> values = new ArrayList<>();
//         List<Integer> intLabels = new ArrayList<>();

//         try (BufferedReader br = new BufferedReader(new FileReader(trainingDataFile))) {
//             String line = br.readLine(); 
//             while ((line = br.readLine()) != null) {
//                 String[] parts = line.split(",");
//                 double[] row = new double[parts.length - 1];
//                 for (int i = 0; i < row.length; i++) {
//                     row[i] = Double.parseDouble(parts[i]);
//                 }
//                 values.add(row);
//                 intLabels.add(Integer.parseInt(parts[parts.length - 1]));
//             }
//         } catch (FileNotFoundException e) {
//             e.printStackTrace();
//         } catch (IOException e) {
//             e.printStackTrace();
//         }

//         // -----------------------------
//         // 1) Your data
//         // -----------------------------

//         double[][] X = values.toArray(new double[0][]);
//         int[] y = intLabels.stream().mapToInt(i -> i).toArray();

//         int nSamples  = X.length;
//         int nFeatures = (nSamples == 0 ? 0 : X[0].length);

//         // Defensive checks
//         if (nSamples == 0 || nFeatures == 0 || y.length != nSamples) {
//             throw new IllegalArgumentException("Bad shapes: X=" + nSamples + "x" + nFeatures + ", y.length=" + y.length);
//         }


//         // -----------------------------------
//         // 2) Wrap as INDArrays / DataSet
//         // -----------------------------------
//         // Ensure floating dtype for both features and labels
//         INDArray features = Nd4j.createFromArray(X).castTo(Nd4j.defaultFloatingPointType());
//         // y -> column vector [nSamples,1], cast to same dtype as features
//         INDArray labels   = Nd4j.createFromArray(y).reshape(nSamples, 1).castTo(features.dataType());

//         DataSet all = new DataSet(features, labels);
//         // // Optional (often helpful): standardize features; need to save and reuse if done
//         // DataNormalization norm = new NormalizerStandardize();
//         // norm.fit(all);
//         // norm.transform(all);

//         // Shuffle and batch
//         System.out.printf("Training data: %d samples, %d features%n", nSamples, nFeatures);
//         long seed = 123;
//         all.shuffle(seed);
//         int batchSize = Math.min(128, nSamples);
//         DataSetIterator trainIter = new ListDataSetIterator<>(all.asList(), batchSize);

//         // -----------------------------------
//         // 3) Define the network
//         // -----------------------------------
//         // One hidden layer, output: 1 unit with sigmoid, XENT loss
//         int nHidden = 16;
//         MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
//                 .seed(seed)
//                 .weightInit(WeightInit.XAVIER)
//                 .updater(new Adam(1e-3))                    // optimizer & LR
//                 .l2(1e-4)
//                 .list()
//                 .layer(new DenseLayer.Builder()
//                         .nIn(nFeatures)
//                         .nOut(nHidden)
//                         .activation(Activation.SIGMOID)
//                         .build())
//                 .layer(new OutputLayer.Builder(LossFunctions.LossFunction.XENT)
//                         .nIn(nHidden)
//                         .nOut(1)
//                         .activation(Activation.SIGMOID)     // predict P(y=1|x)
//                         .build())
//                 .build();

//         model = new MultiLayerNetwork(conf);
//         model.init();
// //        model.setListeners(new ScoreIterationListener(1000));

//         // -----------------------------------
//         // 4) Train
//         // -----------------------------------
//         int epochs = 20;

//         // Create a validation dataset iterator (e.g., using a split from the original dataset)
//         int validationSize = nSamples / 10; // Use 10% of the data for validation
//         DataSetIterator valIter = new ListDataSetIterator<>(all.asList().subList(0, validationSize), validationSize);

//         for (int i = 0; i < epochs; i++) {
//             trainIter.reset();
//             model.fit(trainIter);
//             // at epoch end:
//             double trainLoss = new DataSetLossCalculator(trainIter, true).calculateScore(model);
//             double valLoss   = new DataSetLossCalculator(valIter,   true).calculateScore(model);
//             System.out.printf("epoch %d  trainLoss=%.5f  valLoss=%.5f%n",
//             model.getEpochCount(), trainLoss, valLoss);
//         }

//         // -----------------------------------
//         // 5) Inference: probabilities P(y=1|x)
//         // -----------------------------------
//         INDArray probs = model.output(features, false);  // shape: [nSamples,1], sigmoid outputs in [0,1]

//         // Example: print first 10 probabilities and hard predictions (threshold 0.5)
//         for (int i = 0; i < Math.min(10, nSamples); i++) {
//             double p = probs.getDouble(i);
//             int pred = (p >= 0.5) ? 1 : 0;
//             System.out.printf("i=%d  y=%d  p=%.4f  pred=%d%n", i, y[i], p, pred);
//         }


//         try {
//             ModelSerializer.writeModel(model, new java.io.File(modelFilename), true);
//         } catch (IOException e) {
//             e.printStackTrace();
//         }

//         // // Save the model to a file using an ObjectOutputStream
//         // try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(new java.io.FileOutputStream(modelFilename))) {
//         //     oos.writeObject(model);
//         // } catch (IOException e) {
//         //     e.printStackTrace();
//         // }


//         // Delete the training data file after learning the model
//         java.nio.file.Path path = java.nio.file.Paths.get(trainingDataFile);
//         try {
//             java.nio.file.Files.delete(path);
//         } catch (IOException e) {
//             e.printStackTrace();
//         }
//     }

//     public double predict(SPState state) {
//         // Create a double array for the feature values
//         double[] featureValues = new double[features.size()];
//         for (int i = 0; i < features.size(); i++) {
//             Object value = features.get(i).getValue(state);
//             featureValues[i] = (value instanceof Number) ? ((Number) value).doubleValue() : 0.0;
//         }

//         // Predict using the neural network model
//         // From the featureValues, create an input matrix with one row for the model
//         INDArray features = Nd4j.createFromArray(new double[][] {featureValues}).castTo(Nd4j.defaultFloatingPointType());
//         return model.output(features, false).getDouble(0);
//     }

//     // min_deck_size – the number of cards in the smallest phase deck
//     class SPFeatureMinDeckSize extends SPFeature {
//         public SPFeatureMinDeckSize() {
//             super("min_deck_size", "the number of cards in the smallest phase deck");
//         }

//         public Object getValue(SPState state) {
//             int minDeckSize = Integer.MAX_VALUE;
//             minDeckSize = Math.min(minDeckSize, state.workerDeck.size());
//             minDeckSize = Math.min(minDeckSize, state.buildingDeck.size());
//             minDeckSize = Math.min(minDeckSize, state.aristocratDeck.size());
//             minDeckSize = Math.min(minDeckSize, state.tradingDeck.size());
//             return minDeckSize;
//         }
//     }

//     // points – current player points
//     class SPFeaturePoints extends SPFeature {
//         public SPFeaturePoints() {
//             super("points", "current player points");
//         }

//         public Object getValue(SPState state) {
//             return state.playerPoints[state.playerTurn];
//         }
//     }

//     // points_diff – current player points relative to the opponent (assumes two players)
//     class SPFeaturePointsDiff extends SPFeature {
//         public SPFeaturePointsDiff() {
//             super("points_diff", "current player points relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             return state.playerPoints[state.playerTurn] - state.playerPoints[1 - state.playerTurn];
//         }
//     }

//     // rubles – current player rubles (money)
//     class SPFeatureRubles extends SPFeature {
//         public SPFeatureRubles() {
//             super("rubles", "current player rubles (money)");
//         }

//         public Object getValue(SPState state) {
//             return state.playerRubles[state.playerTurn];
//         }
//     }
    
//     // current_round - current round number
//     class SPFeatureCurrentRound extends SPFeature {
//         public SPFeatureCurrentRound() {
//             super("current_round", "current round number");
//         }

//         public Object getValue(SPState state) {
//             return state.round;
//         }
//     }

//     // current_phase - current phase number
//     class SPFeatureCurrentPhase extends SPFeature {
//         public SPFeatureCurrentPhase() {
//             super("current_phase", "current phase number");
//         }

//         public Object getValue(SPState state) {
//             return state.phase;
//         }
//     }

//     // cards_in_deck_# – number of cards remaining in phase # deck
//     class SPFeatureCardsInDeck extends SPFeature {
//         private int phase;

//         public SPFeatureCardsInDeck(int phase) {
//             super("cards_in_deck_" + phase, "number of cards remaining in phase " + phase + " deck");
//             this.phase = phase;
//         }

//         public Object getValue(SPState state) {
//             if (phase == 0) {
//                 return state.workerDeck.size();
//             } else if (phase == 1) {
//                 return state.buildingDeck.size();
//             } else if (phase == 2) {
//                 return state.aristocratDeck.size();
//             } else {
//                 return state.tradingDeck.size();
//             }
//         }
//     }       

//     // player_#_points – points of player #
//     class SPFeaturePlayerPoints extends SPFeature {
//         private int playerIndex;

//         public SPFeaturePlayerPoints(int playerIndex) {
//             super("player_" + playerIndex + "_points", "points of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             return state.playerPoints[playerIndex];
//         }
//     }

//     // points_phase_#_player_# - points of player # in phase #
//     class SPFeaturePointsPerPhase extends SPFeature {
//         private int phase;
//         private int player;

//         public SPFeaturePointsPerPhase(int phase, int player) {
//             super("points_phase_" + phase + "_player_" + player, "points of player " + player + " in phase " + phase);
//             this.phase = phase;
//             this.player = player;
//         }

//         public Object getValue(SPState state) {
//             ArrayList<SPCard> cards;
//             if (phase == 0) {
//                 cards = state.playerWorkers.get(player);
//             } else if (phase == 1) {
//                 cards = state.playerBuildings.get(player);
//             } else {
//                 cards = state.playerAristocrats.get(player);
//             }
//             return cards.stream().mapToInt(card -> card.points).sum();
//         }
//     }

//     // rubles_phase_#_player_# - rubles of player # in phase #
//     class SPFeatureRublesPerPhase extends SPFeature {
//         private int phase;
//         private int player;

//         public SPFeatureRublesPerPhase(int phase, int player) {
//             super("rubles_phase_" + phase + "_player_" + player, "rubles of player " + player + " in phase " + phase);
//             this.phase = phase;
//             this.player = player;
//         }

//         public Object getValue(SPState state) {
//             ArrayList<SPCard> cards;
//             if (phase == 0) {
//                 cards = state.playerWorkers.get(player);
//             } else if (phase == 1) {
//                 cards = state.playerBuildings.get(player);
//             } else {
//                 cards = state.playerAristocrats.get(player);
//             }
//             return cards.stream().mapToInt(card -> card.rubles).sum();
//         }
//     }

//     // cards_in_hand_# – number of cards in hand of player #
//     class SPFeatureCardsInHandN extends SPFeature {
//         private int playerIndex;

//         public SPFeatureCardsInHandN(int playerIndex) {
//             super("cards_in_hand_" + playerIndex, "number of cards in hand of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             return state.playerHands.get(playerIndex).size();
//         }
//     }

//     // player_#_rubles – rubles (money) of player #
//     class SPFeaturePlayerNRubles extends SPFeature {
//         private int playerIndex;

//         public SPFeaturePlayerNRubles(int playerIndex) {
//             super("player_" + playerIndex + "_rubles", "rubles (money) of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             return state.playerRubles[playerIndex];
//         }
//     }

//     // player_#_points – points of player #
//     class SPFeaturePlayerNPoints extends SPFeature {
//         private int playerIndex;

//         public SPFeaturePlayerNPoints(int playerIndex) {
//             super("player_" + playerIndex + "_points", "points of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             return state.playerPoints[playerIndex];
//         }
//     }

//     // player_#_unique_aristocrat_points – points of unique aristocrats of the current player
//     class SPFeatureUniqueAristocratPoints extends SPFeature {
//         private int playerIndex;

//         public SPFeatureUniqueAristocratPoints(int playerIndex) {
//             super("player_" + playerIndex + "_unique_aristocrat_points", "points of unique aristocrats of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             int uniqueAristocrats = state.playerAristocrats.get(playerIndex).stream().distinct().mapToInt(card -> card.points).sum();
//             return (uniqueAristocrats * (uniqueAristocrats + 1) / 2);
//         }
//     }

//     // player_#_duplicate_aristocrats – number of duplicate aristocrats of the current player
//     class SPFeatureDuplicateAristocrats extends SPFeature {
//         private int playerIndex;

//         public SPFeatureDuplicateAristocrats(int playerIndex) {
//             super("player_" + playerIndex + "_duplicate_aristocrats", "number of duplicate aristocrats of player " + playerIndex);
//             this.playerIndex = playerIndex;
//         }

//         public Object getValue(SPState state) {
//             Set<SPCard> uniqueAristocrats = new HashSet<>(state.playerAristocrats.get(playerIndex));
//             return state.playerAristocrats.get(playerIndex).size() - uniqueAristocrats.size();
//         }
//     }

//     // cards_offered_top – number of cards offered on the top of the deck
//     class SPFeatureCardsOfferedTop extends SPFeature {
//         public SPFeatureCardsOfferedTop() {
//             super("cards_offered_top", "number of cards offered on the top of the deck");
//         }

//         public Object getValue(SPState state) {
//             return state.upperCardRow.size();
//         }
//     }

//     // cards_offered_bottom – number of cards offered on the bottom of the deck
//     class SPFeatureCardsOfferedBottom extends SPFeature {
//         public SPFeatureCardsOfferedBottom() {
//             super("cards_offered_bottom", "number of cards offered on the bottom of the deck");
//         }

//         public Object getValue(SPState state) {
//             return state.lowerCardRow.size();
//         }
//     }

//     // rubles_diff – current player rubles (money) relative to the opponent
//     class SPFeatureRublesDiff extends SPFeature {
//         public SPFeatureRublesDiff() {
//             super("rubles_diff", "current player rubles (money) relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             return state.playerRubles[state.playerTurn] - state.playerRubles[1 - state.playerTurn];
//         }
//     }

//     // points_round_gain – the number of points the current player is gaining per round
//     class SPFeaturePointsRoundGain extends SPFeature {
//         public SPFeaturePointsRoundGain() {
//             super("points_round_gain", "the number of points the current player is gaining per round");
//         }

//         public Object getValue(SPState state) {
//             int pointsPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.points).sum();
//             return pointsPerRound;
//         }
//     }

//     // points_round_gain_diff – the number of points the current player is gaining per round relative to the opponent
//     class SPFeaturePointsRoundGainDiff extends SPFeature {
//         public SPFeaturePointsRoundGainDiff() {
//             super("points_round_gain_diff", "the number of points the current player is gaining per round relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             int pointsPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.points).sum();
//             int opponentPointsPerRound = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum()
//                     + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(card -> card.points).sum();
//             return pointsPerRound - opponentPointsPerRound;
//         }
//     }

//     // rubles_round_gain – the number of rubles the current player is gaining per round
//     class SPFeatureRublesRoundGain extends SPFeature {
//         public SPFeatureRublesRoundGain() {
//             super("rubles_round_gain", "the number of rubles the current player is gaining per round");
//         }

//         public Object getValue(SPState state) {
//             int rublesPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
//             return rublesPerRound;
//         }
//     }

//     // rubles_round_gain_diff – the number of rubles the current player is gaining per round relative to the opponent
//     class SPFeatureRublesRoundGainDiff extends SPFeature {
//         public SPFeatureRublesRoundGainDiff() {
//             super("rubles_round_gain_diff", "the number of rubles the current player is gaining per round relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             int rublesPerRound = state.playerWorkers.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerBuildings.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
//             int opponentRublesPerRound = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum()
//                     + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(card -> card.rubles).sum();
//             return rublesPerRound - opponentRublesPerRound;
//         }
//     }

//     // unique_aristocrats – the number of unique aristocrats of the current player
//     class SPFeatureUniqueAristocrats extends SPFeature {
//         public SPFeatureUniqueAristocrats() {
//             super("unique_aristocrats", "the number of unique aristocrats of the current player");
//         }

//         public Object getValue(SPState state) {
//             return state.playerAristocrats.get(state.playerTurn).stream().distinct().count();
//         }
//     }

//     // unique_aristocrats_diff – the number of unique aristocrats of the current player relative to the opponent
//     class SPFeatureUniqueAristocratsDiff extends SPFeature {
//         public SPFeatureUniqueAristocratsDiff() {
//             super("unique_aristocrats_diff", "the number of unique aristocrats of the current player relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             long uniqueAristocrats = state.playerAristocrats.get(state.playerTurn).stream().distinct().count();
//             long opponentUniqueAristocrats = state.playerAristocrats.get(1 - state.playerTurn).stream().distinct().count();
//             return uniqueAristocrats - opponentUniqueAristocrats;
//         }
//     }

//     // cards_in_hand – the number of cards in the current player hand
//     class SPFeatureCardsInHand extends SPFeature {
//         public SPFeatureCardsInHand() {
//             super("cards_in_hand", "the number of cards in the current player hand");
//         }

//         public Object getValue(SPState state) {
//             return state.playerHands.get(state.playerTurn).size();
//         }
//     }

//     // cards_in_hand_diff – the number of cards in the current player hand relative to the opponent
//     class SPFeatureCardsInHandDiff extends SPFeature {
//         public SPFeatureCardsInHandDiff() {
//             super("cards_in_hand_diff", "the number of cards in the current player hand relative to the opponent");
//         }

//         public Object getValue(SPState state) {
//             int cardsInHand = state.playerHands.get(state.playerTurn).size();
//             int opponentCardsInHand = state.playerHands.get(1 - state.playerTurn).size();
//             return cardsInHand - opponentCardsInHand;
//         }   
//     }

//     public static void main(String[] args) {
//         new EndScore();
//     }

// }