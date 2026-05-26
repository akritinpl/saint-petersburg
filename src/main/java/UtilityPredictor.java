import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.deeplearning4j.datasets.iterator.utilty.ListDataSetIterator;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.conf.layers.OutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.optimize.listeners.ScoreIterationListener;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.dataset.api.iterator.DataSetIterator;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;
import org.nd4j.linalg.ops.transforms.Transforms;

public class UtilityPredictor{
    String modelFilename = "UtilityPredictor.model";
    private Map<String, Integer> cardIndexMap = new HashMap<>();
    private List<double[]> featureList = new ArrayList<>();
    private List<Double> utilityList = new ArrayList<>();
    private MultiLayerNetwork model;
    private boolean isTrained = false;

    public UtilityPredictor() {
        initializeModel();
    }

    private void initializeModel() {
        try {
            if (java.nio.file.Files.exists(java.nio.file.Paths.get(modelFilename))) {
                model = ModelSerializer.restoreMultiLayerNetwork(new java.io.File(modelFilename));
                isTrained = true;
                System.out.println("Model loaded from " + modelFilename);
                System.out.println(model.summary());
            } else {
                System.out.println("Model file does not exist. Call learnModel() to train a new model.");
            }
        } catch (IOException e) {
            System.err.println("Error loading model: " + e.getMessage());
            System.out.println("Will train a new model when learnModel() is called.");
        }
    }

    public void loadData(String csvFilePath, int playerNumber) throws IOException {
        // Clear previous data
        cardIndexMap.clear();
        featureList.clear();
        utilityList.clear();
        
        BufferedReader reader = new BufferedReader(new FileReader(csvFilePath));
        String line = reader.readLine(); // Read header
        
        if (line == null) {
            reader.close();
            throw new IOException("CSV file is empty");
        }
        
        String[] headers = line.split(",");
        System.out.println("CSV headers: " + Arrays.toString(headers));
        
        String targetUtilityColumn = (playerNumber == 0) ? "player_0_utility" : "player_1_utility";
        int cardNameCol = -1;
        int utilityCol = -1;
        
        for (int i = 0; i < headers.length; i++) {
            String header = headers[i].trim();
            if ("card_name".equals(header)) {
                cardNameCol = i;
            } else if (targetUtilityColumn.equals(header)) {
                utilityCol = i;
            }
        }
        
        if (cardNameCol == -1 || utilityCol == -1) {
            reader.close();
            throw new IOException("Required columns not found. Looking for 'card_name' and '" + targetUtilityColumn + "'");
        }
        
        System.out.println("Using card_name column: " + cardNameCol + ", utility column: " + utilityCol);
        
        int lineNumber = 1;
        int skippedLines = 0;
        int loadedLines = 0;

        while ((line = reader.readLine()) != null) {
            lineNumber++;
            
            if (line.trim().isEmpty()) {
                skippedLines++;
                continue;
            }

            String[] tokens = line.split(",");
            
            if (tokens.length <= Math.max(cardNameCol, utilityCol)) {
                skippedLines++;
                continue;
            }

            String cardName = tokens[cardNameCol].trim();
            String utilityStr = tokens[utilityCol].trim();
            
            try {
                double utility = Double.parseDouble(utilityStr);
                
                if (!cardIndexMap.containsKey(cardName)) {
                    cardIndexMap.put(cardName, cardIndexMap.size());
                }

                int cardIdx = cardIndexMap.get(cardName);
                double[] features = new double[cardIndexMap.size()];
                features[cardIdx] = 1.0;

                featureList.add(features);
                utilityList.add(utility);
                loadedLines++;
                
            } catch (NumberFormatException e) {
                skippedLines++;
                continue;
            }
        }
        reader.close();

        System.out.println("Successfully loaded " + loadedLines + " data points, skipped " + skippedLines + " lines");

        // Fix feature vectors to have the same length
        int totalCards = cardIndexMap.size();
        for (int i = 0; i < featureList.size(); i++) {
            double[] oldFeatures = featureList.get(i);
            if (oldFeatures.length < totalCards) {
                double[] newFeatures = new double[totalCards];
                System.arraycopy(oldFeatures, 0, newFeatures, 0, oldFeatures.length);
                featureList.set(i, newFeatures);
            }
        }
        
        System.out.println("Total unique cards: " + totalCards);
        
        // Print utility value statistics
        if (!utilityList.isEmpty()) {
            double minUtility = Collections.min(utilityList);
            double maxUtility = Collections.max(utilityList);
            double avgUtility = utilityList.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            System.out.println("Utility range: " + minUtility + " to " + maxUtility + ", average: " + avgUtility);
        }
    }

    public void learnModel() {
        String trainingDataFile = "utilities_per_card.csv";
        int playerNumber = 0; // Default to player 0 utilities
        
        try {
            // Load the training data
            System.out.println("Loading training data...");
            loadData(trainingDataFile, playerNumber);
            
            // Prepare the data for neural network training
            double[][] X = getFeatureMatrix();
            double[] y = getUtilities();

            int nSamples = X.length;
            int nFeatures = (nSamples == 0 ? 0 : X[0].length);

            if (nSamples == 0 || nFeatures == 0) {
                throw new IllegalArgumentException("No training data available");
            }

            System.out.printf("Training data: %d samples, %d features%n", nSamples, nFeatures);

            // Wrap as INDArrays / DataSet
            INDArray features = Nd4j.createFromArray(X);
            INDArray labels = Nd4j.createFromArray(y).reshape(nSamples, 1);

            DataSet allData = new DataSet(features, labels);
            
            // Shuffle and batch
            long seed = 123;
            allData.shuffle(seed);
            int batchSize = Math.min(64, nSamples);
            DataSetIterator trainIter = new ListDataSetIterator<>(allData.asList(), batchSize);

            // Define the neural network for regression
            int nHidden1 = 32;
            int nHidden2 = 16;
            
            MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
                    .seed(seed)
                    .weightInit(WeightInit.XAVIER)
                    .updater(new Adam(0.001))
                    .list()
                    .layer(new DenseLayer.Builder()
                            .nIn(nFeatures)
                            .nOut(nHidden1)
                            .activation(Activation.RELU)
                            .build())
                    .layer(new DenseLayer.Builder()
                            .nIn(nHidden1)
                            .nOut(nHidden2)
                            .activation(Activation.RELU)
                            .build())
                    .layer(new OutputLayer.Builder(LossFunctions.LossFunction.MSE)
                            .nIn(nHidden2)
                            .nOut(1)
                            .activation(Activation.IDENTITY)
                            .build())
                    .build();

            model = new MultiLayerNetwork(conf);
            model.init();
            model.setListeners(new ScoreIterationListener(100));

            // Train the model
            int epochs = 30;
            System.out.println("Starting training...");
            for (int i = 0; i < epochs; i++) {
                trainIter.reset();
                model.fit(trainIter);
                
                if ((i + 1) % 10 == 0) {
                    INDArray predictions = model.output(features, false);
                    INDArray actuals = labels;
                    double mse = Transforms.pow(predictions.sub(actuals), 2).meanNumber().doubleValue();
                    System.out.printf("Epoch %d - MSE: %.6f%n", i + 1, mse);
                }
            }

            // Save the model
            ModelSerializer.writeModel(model, new java.io.File(modelFilename), true);
            isTrained = true;
            System.out.println("Model saved to " + modelFilename);

        } catch (Exception e) {
            System.err.println("Error during model training: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public double predictUtility(String cardName) {
        if (!isTrained || model == null) {
            throw new IllegalStateException("Model not trained. Call learnModel() first.");
        }
        
        if (!cardIndexMap.containsKey(cardName)) {
            throw new IllegalArgumentException("Card not found in training data: " + cardName);
        }

        int idx = cardIndexMap.get(cardName);
        double[] inputFeature = new double[cardIndexMap.size()];
        inputFeature[idx] = 1.0;

        // Predict using the neural network model
        INDArray features = Nd4j.createFromArray(new double[][]{inputFeature});
        return model.output(features, false).getDouble(0);
    }

    public void predictAllCards() {
        if (!isTrained || model == null) {
            throw new IllegalStateException("Model not trained. Call learnModel() first.");
        }
        
        System.out.println("\n=== Predictions for all cards ===");
        List<String> allCards = getAllCardNames();
        for (String card : allCards) {
            try {
                double predictedUtility = predictUtility(card);
                System.out.printf("%-25s: %8.4f%n", card, predictedUtility);
            } catch (IllegalArgumentException e) {
                System.out.println(e.getMessage());
            }
        }
    }

    public List<String> getAllCardNames() {
        return new ArrayList<>(cardIndexMap.keySet());
    }

    private double[][] getFeatureMatrix() {
        return featureList.toArray(new double[0][]);
    }

    private double[] getUtilities() {
        double[] utilities = new double[utilityList.size()];
        for (int i = 0; i < utilityList.size(); i++) {
            utilities[i] = utilityList.get(i);
        }
        return utilities;
    }

    public static void main(String[] args) {
        try {
            UtilityPredictor predictor = new UtilityPredictor();
            
            // If model doesn't exist, train it
            if (!predictor.isTrained) {
                System.out.println("Training new model...");
                predictor.learnModel();
            }

            
        } catch (Exception e) {
            System.err.println("Error in main: " + e.getMessage());
            e.printStackTrace();
        }
    }
}