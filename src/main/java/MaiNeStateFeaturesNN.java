import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.deeplearning4j.datasets.iterator.utilty.ListDataSetIterator;
import org.deeplearning4j.earlystopping.scorecalc.DataSetLossCalculator;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.conf.layers.OutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.dataset.api.iterator.DataSetIterator;
import org.nd4j.linalg.dataset.api.preprocessor.DataNormalization;
import org.nd4j.linalg.dataset.api.preprocessor.NormalizerStandardize;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;

public class MaiNeStateFeaturesNN {
    String modelFilename = "MaiNeNNwoRoundsRemaining.model";
    ArrayList<SPFeature> features;
    private MultiLayerNetwork model;
    private UtilityPredictor utilityPredictor; // Add utility predictor

    // private MaiNeRoundsRemaining roundsPredictor;

    public ArrayList<Object> getFeatureValues(SPState state) {
        ArrayList<Object> values = new ArrayList<>();
        for (SPFeature feature : features) {
            values.add(feature.getValue(state));
        }
        return values;
    }

    public MaiNeStateFeaturesNN() {
        features = new ArrayList<>();
        
        // Initialize utility predictor
        try {
            utilityPredictor = new UtilityPredictor();
            utilityPredictor.loadData("utilities_per_card.csv", 0); // Load player 0 utilities
        } catch (IOException e) {
            System.err.println("Warning: Could not load utility predictor: " + e.getMessage());
            utilityPredictor = null;
        }
        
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
        
        // NEW: Add card utility features
        features.add(new SPFeatureHandUtility(utilityPredictor));
        features.add(new SPFeatureHandUtilityDiff(utilityPredictor));
        features.add(new SPFeaturePlayedCardsUtility(utilityPredictor));
        features.add(new SPFeaturePlayedCardsUtilityDiff(utilityPredictor));
        features.add(new SPFeatureTotalUtility(utilityPredictor));
        features.add(new SPFeatureTotalUtilityDiff(utilityPredictor));

        // Initialize rounds predictor
        // this.roundsPredictor = new MaiNeRoundsRemaining();
        
        // Add rounds prediction as a feature
        // features.add(new SPFeatureRoundsPrediction(roundsPredictor));

        initializeModel();
    }

    private void initializeModel() {
        if (!java.nio.file.Files.exists(java.nio.file.Paths.get(modelFilename))) {
            System.out.println("Model file does not exist. Generating model...");
            learnModel();
        }

        try {
            model = ModelSerializer.restoreMultiLayerNetwork(new java.io.File(modelFilename));
            System.out.println("Model loaded from " + modelFilename);
            System.out.println(model.summary());
        } catch (IOException e) {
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
        List<Integer> intLabels = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(trainingDataFile))) {
            String line = br.readLine(); 
            while ((line = br.readLine()) != null) {
                String[] parts = line.split(","); 
                double[] row = new double[parts.length - 1];
                for (int i = 0; i < row.length; i++) {
                    row[i] = Double.parseDouble(parts[i]);
                }
                values.add(row);
                intLabels.add(Integer.parseInt(parts[parts.length - 1]));
            }
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        // -----------------------------
        // 1) Your data
        // -----------------------------

        double[][] X = values.toArray(new double[0][]);
        int[] y = intLabels.stream().mapToInt(i -> i).toArray();

        int nSamples  = X.length;
        int nFeatures = (nSamples == 0 ? 0 : X[0].length);

        // Defensive checks
        if (nSamples == 0 || nFeatures == 0 || y.length != nSamples) {
            throw new IllegalArgumentException("Bad shapes: X=" + nSamples + "x" + nFeatures + ", y.length=" + y.length);
        }


        // -----------------------------------
        // 2) Wrap as INDArrays / DataSet
        // -----------------------------------
        // Ensure floating dtype for both features and labels
        INDArray features = Nd4j.createFromArray(X).castTo(Nd4j.defaultFloatingPointType());
        // y -> column vector [nSamples,1], cast to same dtype as features
        INDArray labels   = Nd4j.createFromArray(y).reshape(nSamples, 1).castTo(features.dataType());

        DataSet all = new DataSet(features, labels);
        // Optional (often helpful): standardize features; need to save and reuse if done
        DataNormalization norm = new NormalizerStandardize();
        norm.fit(all);
        norm.transform(all);

        // Shuffle and batch
        System.out.printf("Training data: %d samples, %d features%n", nSamples, nFeatures);
        long seed = 123;
        all.shuffle(seed);
        int batchSize = Math.min(128, nSamples);
        DataSetIterator trainIter = new ListDataSetIterator<>(all.asList(), batchSize);
        

        // -----------------------------------
        // 3) Define the network
        // -----------------------------------
        // One hidden layer, output: 1 unit with sigmoid, XENT loss
        MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
            .seed(seed)
            .weightInit(WeightInit.XAVIER)
            .updater(new Adam(1e-3))
            .l2(1e-4)
            .list()
            .layer(new DenseLayer.Builder()
                    .nIn(nFeatures)
                    .nOut(128)  // Increased capacity
                    .activation(Activation.RELU)  // ReLU instead of SIGMOID
                    .build())
            .layer(new DenseLayer.Builder()
                    .nIn(128)
                    .nOut(64)
                    .activation(Activation.RELU)
                    .build())
            .layer(new DenseLayer.Builder()
                    .nIn(64)
                    .nOut(32)
                    .activation(Activation.RELU)
                    .build())
            .layer(new OutputLayer.Builder(LossFunctions.LossFunction.XENT)
                    .nIn(32)
                    .nOut(1)
                    .activation(Activation.SIGMOID)
                    .build())
            .build();

        model = new MultiLayerNetwork(conf);
        model.init();
//        model.setListeners(new ScoreIterationListener(1000));

        // -----------------------------------
        // 4) Train
        // -----------------------------------
        int epochs = 100;

        // Create a validation dataset iterator (e.g., using a split from the original dataset)
        int validationSize = nSamples / 20; // Use 10% of the data for validation
        DataSetIterator valIter = new ListDataSetIterator<>(all.asList().subList(0, validationSize), validationSize);

        // Add early stopping logic
        double bestValLoss = Double.MAX_VALUE;
        int patience = 10;
        int patienceCounter = 0;

        for (int i = 0; i < epochs; i++) {
            trainIter.reset();
            model.fit(trainIter);
            // at epoch end:
            double trainLoss = new DataSetLossCalculator(trainIter, true).calculateScore(model);
            double valLoss   = new DataSetLossCalculator(valIter,   true).calculateScore(model);
            System.out.printf("epoch %d  trainLoss=%.5f  valLoss=%.5f%n",
            model.getEpochCount(), trainLoss, valLoss);

            // Early stopping check
            if (valLoss < bestValLoss) {
            bestValLoss = valLoss;
            patienceCounter = 0;
            // Save best model
            try {
                ModelSerializer.writeModel(model, new File("best_model.model"), true);
            } catch (IOException e) { e.printStackTrace(); }
            } else {
            patienceCounter++;
            if (patienceCounter >= patience) {
            System.out.println("Early stopping at epoch " + (i+1));
            // Load best model
            try {
                model = ModelSerializer.restoreMultiLayerNetwork(new File("best_model.model"));
            } catch (IOException e) { e.printStackTrace(); }
            break;
            }
            }
        }

        // -----------------------------------
        // 5) Inference: probabilities P(y=1|x)
        // -----------------------------------
        INDArray probs = model.output(features, false);  // shape: [nSamples,1], sigmoid outputs in [0,1]

        // Example: print first 10 probabilities and hard predictions (threshold 0.5)
        for (int i = 0; i < Math.min(10, nSamples); i++) {
            double p = probs.getDouble(i);
            int pred = (p >= 0.5) ? 1 : 0;
            System.out.printf("i=%d  y=%d  p=%.4f  pred=%d%n", i, y[i], p, pred);
        }


        try {
            ModelSerializer.writeModel(model, new java.io.File(modelFilename), true);
        } catch (IOException e) {
            e.printStackTrace();
        }

        // // Save the model to a file using an ObjectOutputStream
        // try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(new java.io.FileOutputStream(modelFilename))) {
        //     oos.writeObject(model);
        // } catch (IOException e) {
        //     e.printStackTrace();
        // }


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
        for (int i = 0; i < features.size(); i++) {
            Object value = features.get(i).getValue(state);
            featureValues[i] = (value instanceof Number) ? ((Number) value).doubleValue() : 0.0;
        }

        // Predict using the neural network model
       //  INDArray features = Nd4j.createFromArray(new double[][] {featureValues}).castTo(Nd4j.defaultFloatingPointType());

       // Get the expected input size from the model
    int modelInputSize = model.layerInputSize(0);
    double[] modelFeatures = Arrays.copyOf(featureValues, modelInputSize);
    
    INDArray features = Nd4j.createFromArray(new double[][] {modelFeatures})
                           .castTo(Nd4j.defaultFloatingPointType());
    return model.output(features, false).getDouble(0);
    }

    // ========== NEW UTILITY-BASED FEATURES ==========

    // Utility of cards in hand
    class SPFeatureHandUtility extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeatureHandUtility(UtilityPredictor predictor) {
            super("hand_utility", "total utility of cards in current player's hand");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            double totalUtility = 0.0;
            for (SPCard card : state.playerHands.get(state.playerTurn)) {
                try {
                    totalUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Card not found in predictor, skip it
                }
            }
            return totalUtility;
        }
    }

    // Utility difference of cards in hand
    class SPFeatureHandUtilityDiff extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeatureHandUtilityDiff(UtilityPredictor predictor) {
            super("hand_utility_diff", "utility difference of cards in hand between current player and opponent");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            double currentUtility = 0.0;
            double opponentUtility = 0.0;
            
            // Current player hand utility
            for (SPCard card : state.playerHands.get(state.playerTurn)) {
                try {
                    currentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            // Opponent hand utility
            for (SPCard card : state.playerHands.get(1 - state.playerTurn)) {
                try {
                    opponentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            return currentUtility - opponentUtility;
        }
    }

    // Utility of played cards (workers, buildings, aristocrats)
    class SPFeaturePlayedCardsUtility extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeaturePlayedCardsUtility(UtilityPredictor predictor) {
            super("played_cards_utility", "total utility of cards played by current player");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            double totalUtility = 0.0;
            
            // Workers
            for (SPCard card : state.playerWorkers.get(state.playerTurn)) {
                try {
                    totalUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            // Buildings
            for (SPCard card : state.playerBuildings.get(state.playerTurn)) {
                try {
                    totalUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            // Aristocrats
            for (SPCard card : state.playerAristocrats.get(state.playerTurn)) {
                try {
                    totalUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            return totalUtility;
        }
    }

    // Utility difference of played cards
    class SPFeaturePlayedCardsUtilityDiff extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeaturePlayedCardsUtilityDiff(UtilityPredictor predictor) {
            super("played_cards_utility_diff", "utility difference of played cards between current player and opponent");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            double currentUtility = 0.0;
            double opponentUtility = 0.0;
            
            // Current player played cards utility
            for (SPCard card : state.playerWorkers.get(state.playerTurn)) {
                try {
                    currentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            for (SPCard card : state.playerBuildings.get(state.playerTurn)) {
                try {
                    currentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            for (SPCard card : state.playerAristocrats.get(state.playerTurn)) {
                try {
                    currentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            // Opponent played cards utility
            for (SPCard card : state.playerWorkers.get(1 - state.playerTurn)) {
                try {
                    opponentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            for (SPCard card : state.playerBuildings.get(1 - state.playerTurn)) {
                try {
                    opponentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            for (SPCard card : state.playerAristocrats.get(1 - state.playerTurn)) {
                try {
                    opponentUtility += predictor.predictUtility(card.name);
                } catch (Exception e) {
                    // Skip card
                }
            }
            
            return currentUtility - opponentUtility;
        }
    }

    // Total utility (hand + played cards)
    class SPFeatureTotalUtility extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeatureTotalUtility(UtilityPredictor predictor) {
            super("total_utility", "total utility of all cards owned by current player");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            SPFeatureHandUtility handUtil = new SPFeatureHandUtility(predictor);
            SPFeaturePlayedCardsUtility playedUtil = new SPFeaturePlayedCardsUtility(predictor);
            
            double handUtility = ((Number) handUtil.getValue(state)).doubleValue();
            double playedUtility = ((Number) playedUtil.getValue(state)).doubleValue();
            
            return handUtility + playedUtility;
        }
    }

    // Total utility difference
    class SPFeatureTotalUtilityDiff extends SPFeature {
        private UtilityPredictor predictor;
        
        public SPFeatureTotalUtilityDiff(UtilityPredictor predictor) {
            super("total_utility_diff", "total utility difference between current player and opponent");
            this.predictor = predictor;
        }

        public Object getValue(SPState state) {
            if (predictor == null) return 0.0;
            
            SPFeatureHandUtilityDiff handUtilDiff = new SPFeatureHandUtilityDiff(predictor);
            SPFeaturePlayedCardsUtilityDiff playedUtilDiff = new SPFeaturePlayedCardsUtilityDiff(predictor);
            
            double handUtilityDiff = ((Number) handUtilDiff.getValue(state)).doubleValue();
            double playedUtilityDiff = ((Number) playedUtilDiff.getValue(state)).doubleValue();
            
            return handUtilityDiff + playedUtilityDiff;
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

    public static void main(String[] args) {
        new MaiNeStateFeaturesNN();
    }
}