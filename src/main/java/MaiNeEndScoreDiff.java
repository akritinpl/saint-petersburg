import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

import org.deeplearning4j.datasets.iterator.utilty.ListDataSetIterator;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.conf.layers.OutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.common.primitives.Pair;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.dataset.api.iterator.DataSetIterator;
import org.nd4j.linalg.dataset.api.preprocessor.Normalizer;
import org.nd4j.linalg.dataset.api.preprocessor.NormalizerStandardize;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;

public class MaiNeEndScoreDiff {

    String modelFilename = "MaiNeEndScoreDiff.model";
    private MultiLayerNetwork model;
    private NormalizerStandardize normalizer;
    ArrayList<SPFeature> features;
    File modelFile = new File(modelFilename);

    public MaiNeEndScoreDiff() {
        System.out.println("Starting MaiNeEndScoreDiff ...");
        features = new ArrayList<>();
        features.add(new SPFeatureCurrentRound());
        features.add(new SPFeatureCurrentPhase());
        for (int phase = 0; phase < 4; phase++) {
            features.add(new SPFeatureCardsInDeck(phase));
        }
        features.add(new SPFeatureMinDeckSize());

        features.add(new SPFeaturePointsDiff());
        features.add(new SPFeatureRublesDiff());
        features.add(new SPFeatureUniqueAristocrats());
        features.add(new SPFeatureUniqueAristocratsDiff());
        features.add(new SPFeatureCardsInHand());
        features.add(new SPFeatureCardsInHandDiff());
        features.add(new SPFeaturePointsRoundGain());
        features.add(new SPFeaturePointsRoundGainDiff());
        features.add(new SPFeatureRublesRoundGain());
        features.add(new SPFeatureRublesRoundGainDiff());

        // generateCSVData("end_score_diff.csv", 1000);

        initializeModel();
    }

    private void initializeModel() {
        if (!modelFile.exists()) {
            System.out.println("Model file does not exist. Generating model...");
            learnModel();
        }

        try {
            Pair<MultiLayerNetwork, Normalizer> pair =
                ModelSerializer.restoreMultiLayerNetworkAndNormalizer(modelFile, true);
            model = pair.getFirst();
            this.normalizer = (NormalizerStandardize) pair.getSecond();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public ArrayList<Object> getFeatureValues(SPState state) {
        ArrayList<Object> values = new ArrayList<>();
        for (SPFeature feature : features) {
            values.add(feature.getValue(state));
        }
        return values;
    }

    public String getCSVHeader() {
        StringBuilder header = new StringBuilder();
        for (SPFeature feature : features) {
            header.append(feature.getName()).append(",");
        }
        header.append("end_score_diff");
        return header.toString();
    }

    private String getCSVRow(SPState state, int[] finalPoints) {
        int current = state.playerTurn;
        int opponent = 1 - current;
        int diff = finalPoints[current] - finalPoints[opponent];

        StringBuilder row = new StringBuilder();
        for (SPFeature feature : features) {
            row.append(feature.getValue(state)).append(",");
        }
        row.append(diff);
        return row.toString();
    }

    public String getCSVRows(SPGameTranscript transcript) {
        StringBuilder rows = new StringBuilder();
        SPState terminal = transcript.getStates().get(transcript.getStates().size() - 1);
        int[] finalPoints = terminal.playerPoints;
        for (SPState state : transcript.getStates()) {
            rows.append(getCSVRow(state, finalPoints)).append("\n");
        }
        return rows.toString();
    }

    public void generateCSVData(String filename, int numGames) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
            writer.println(getCSVHeader());
            SPPlayerFlatMC player1 = new SPPlayerFlatMC();
            player1.numSimulationsPerAction = 100;
            MaiNePlayer player2 = new MaiNePlayer();
            player2.numSimulationsPerAction = 100;

            long startTime = System.currentTimeMillis();
            for (int i = 0; i < numGames; i++) {
                SPGameTranscript transcript = SPSimulateGame.simulateGame(player1, player2);
                writer.print(getCSVRows(transcript));
            }
            long endTime = System.currentTimeMillis();
            System.out.println("Generated " + numGames + " games in " + (endTime - startTime) / 1000.0 + " seconds.");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void learnModel() {
        String trainingDataFile = "end_score_diff.csv";

        if (!new File(trainingDataFile).exists()) {
            System.out.println("Training CSV not found. Generating end_score_diff.csv ...");
            generateCSVData(trainingDataFile, 1000);
        }

        List<double[]> Xlist = new ArrayList<>();
        List<Double> ylist = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(trainingDataFile))) {
            br.readLine();
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split(",");
                double[] row = new double[parts.length - 1];
                for (int i = 0; i < row.length; i++) row[i] = Double.parseDouble(parts[i]);
                Xlist.add(row);
                ylist.add(Double.parseDouble(parts[parts.length - 1]));
            }
        } catch (IOException e) {
            e.printStackTrace();
            return;
        }

        int nSamples = Xlist.size();
        if (nSamples == 0) {
            System.err.println("No training data found in " + trainingDataFile + ". Consider generating CSV first.");
            return;
        }
        int nFeatures = Xlist.get(0).length;

        double[][] X = Xlist.toArray(new double[0][]);
        double[] y = ylist.stream().mapToDouble(d -> d).toArray();

        INDArray featuresArray = Nd4j.createFromArray(X);
        INDArray labelsArray = Nd4j.createFromArray(y).reshape(nSamples, 1);

        DataSet allData = new DataSet(featuresArray, labelsArray);
        allData.shuffle(123);

        normalizer = new NormalizerStandardize();
        normalizer.fit(allData);
        normalizer.transform(allData);

        int nHidden = 32;
        MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
            .seed(123)
            .weightInit(WeightInit.XAVIER)
            .updater(new Adam(1e-3))
            .l2(1e-4)
            .list()
            .layer(new DenseLayer.Builder().nIn(nFeatures).nOut(nHidden).activation(Activation.RELU).build())
            .layer(new DenseLayer.Builder().nIn(nHidden).nOut(nHidden / 2).activation(Activation.RELU).build())
            .layer(new OutputLayer.Builder(LossFunctions.LossFunction.MSE).activation(Activation.IDENTITY).nIn(nHidden / 2).nOut(1).build())
            .build();

        MultiLayerNetwork model = new MultiLayerNetwork(conf);
        model.init();
        this.model = model;

        int batchSize = Math.min(128, nSamples);
        DataSetIterator trainIter = new ListDataSetIterator<>(allData.asList(), batchSize);

        int epochs = 50;
        for (int i = 0; i < epochs; i++) {
            trainIter.reset();
            this.model.fit(trainIter);
        }

        try {
            ModelSerializer.writeModel(this.model, modelFile, true, normalizer);
            System.out.println("Model and Normalizer saved to " + modelFilename);
        } catch (IOException e) {
            System.err.println("Error saving the model: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public double predictEndScoreDiff(SPState state) {
        if (model == null) {
            System.err.println("Error: Model is not initialized or loaded.");
            return Double.NaN;
        }

        ArrayList<Object> featureValues = getFeatureValues(state);
        double[] input = new double[featureValues.size()];
        for (int i = 0; i < featureValues.size(); i++) {
            input[i] = ((Number) featureValues.get(i)).doubleValue();
        }

        INDArray features = Nd4j.createFromArray(input).reshape(1, input.length);
        if (normalizer != null) {
            normalizer.transform(features);
        }
        return model.output(features, false).getDouble(0);
    }

    // ===== Feature definitions (mirrored from MaiNeRoundsRemaining) =====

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

    class SPFeatureCurrentRound extends SPFeature {
        public SPFeatureCurrentRound() {
            super("current_round", "current round number");
        }

        public Object getValue(SPState state) { return state.round; }
    }

    class SPFeatureCurrentPhase extends SPFeature {
        public SPFeatureCurrentPhase() {
            super("current_phase", "current phase number");
        }

        public Object getValue(SPState state) { return state.phase; }
    }

    // --- Added predictive features ---
    class SPFeaturePointsDiff extends SPFeature {
        public SPFeaturePointsDiff() { super("points_diff", "current player points minus opponent points"); }
        public Object getValue(SPState state) {
            return state.playerPoints[state.playerTurn] - state.playerPoints[1 - state.playerTurn];
        }
    }

    class SPFeatureRublesDiff extends SPFeature {
        public SPFeatureRublesDiff() { super("rubles_diff", "current player rubles minus opponent rubles"); }
        public Object getValue(SPState state) {
            return state.playerRubles[state.playerTurn] - state.playerRubles[1 - state.playerTurn];
        }
    }

    class SPFeatureCardsInDeck extends SPFeature {
        private int phase;
        public SPFeatureCardsInDeck(int phase) {
            super("cards_in_deck_" + phase, "number of cards remaining in phase " + phase + " deck");
            this.phase = phase;
        }

        public Object getValue(SPState state) {
            if (phase == 0) return state.workerDeck.size();
            else if (phase == 1) return state.buildingDeck.size();
            else if (phase == 2) return state.aristocratDeck.size();
            else return state.tradingDeck.size();
        }
    }

    // Removed per-phase per-player sum features to reduce redundancy/noise

    class SPFeatureUniqueAristocrats extends SPFeature {
        public SPFeatureUniqueAristocrats() { super("unique_aristocrats", "unique aristocrats count for current player"); }
        public Object getValue(SPState state) { return state.playerAristocrats.get(state.playerTurn).stream().distinct().count(); }
    }

    class SPFeatureUniqueAristocratsDiff extends SPFeature {
        public SPFeatureUniqueAristocratsDiff() { super("unique_aristocrats_diff", "unique aristocrats diff current - opponent"); }
        public Object getValue(SPState state) {
            long u = state.playerAristocrats.get(state.playerTurn).stream().distinct().count();
            long v = state.playerAristocrats.get(1 - state.playerTurn).stream().distinct().count();
            return u - v;
        }
    }

    class SPFeatureCardsInHand extends SPFeature {
        public SPFeatureCardsInHand() { super("cards_in_hand", "cards in hand for current player"); }
        public Object getValue(SPState state) { return state.playerHands.get(state.playerTurn).size(); }
    }

    class SPFeatureCardsInHandDiff extends SPFeature {
        public SPFeatureCardsInHandDiff() { super("cards_in_hand_diff", "cards in hand diff current - opponent"); }
        public Object getValue(SPState state) {
            return state.playerHands.get(state.playerTurn).size() - state.playerHands.get(1 - state.playerTurn).size();
        }
    }

    class SPFeaturePointsRoundGain extends SPFeature {
        public SPFeaturePointsRoundGain() { super("points_round_gain", "points gained per round by current player"); }
        public Object getValue(SPState state) {
            int a = state.playerWorkers.get(state.playerTurn).stream().mapToInt(c -> c.points).sum();
            int b = state.playerBuildings.get(state.playerTurn).stream().mapToInt(c -> c.points).sum();
            int c = state.playerAristocrats.get(state.playerTurn).stream().mapToInt(c2 -> c2.points).sum();
            return a + b + c;
        }
    }

    class SPFeaturePointsRoundGainDiff extends SPFeature {
        public SPFeaturePointsRoundGainDiff() { super("points_round_gain_diff", "points per round diff current - opponent"); }
        public Object getValue(SPState state) {
            int me = state.playerWorkers.get(state.playerTurn).stream().mapToInt(c -> c.points).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(c -> c.points).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(c -> c.points).sum();
            int opp = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(c -> c.points).sum()
                    + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(c -> c.points).sum()
                    + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(c -> c.points).sum();
            return me - opp;
        }
    }

    class SPFeatureRublesRoundGain extends SPFeature {
        public SPFeatureRublesRoundGain() { super("rubles_round_gain", "rubles gained per round by current player"); }
        public Object getValue(SPState state) {
            int a = state.playerWorkers.get(state.playerTurn).stream().mapToInt(c -> c.rubles).sum();
            int b = state.playerBuildings.get(state.playerTurn).stream().mapToInt(c -> c.rubles).sum();
            int c = state.playerAristocrats.get(state.playerTurn).stream().mapToInt(c2 -> c2.rubles).sum();
            return a + b + c;
        }
    }

    class SPFeatureRublesRoundGainDiff extends SPFeature {
        public SPFeatureRublesRoundGainDiff() { super("rubles_round_gain_diff", "rubles per round diff current - opponent"); }
        public Object getValue(SPState state) {
            int me = state.playerWorkers.get(state.playerTurn).stream().mapToInt(c -> c.rubles).sum()
                    + state.playerBuildings.get(state.playerTurn).stream().mapToInt(c -> c.rubles).sum()
                    + state.playerAristocrats.get(state.playerTurn).stream().mapToInt(c -> c.rubles).sum();
            int opp = state.playerWorkers.get(1 - state.playerTurn).stream().mapToInt(c -> c.rubles).sum()
                    + state.playerBuildings.get(1 - state.playerTurn).stream().mapToInt(c -> c.rubles).sum()
                    + state.playerAristocrats.get(1 - state.playerTurn).stream().mapToInt(c -> c.rubles).sum();
            return me - opp;
        }
    }

    // Removed per-player absolute features and duplicates in favor of diffs

    class SPFeatureCardsOfferedTop extends SPFeature {
        public SPFeatureCardsOfferedTop() {
            super("cards_offered_top", "number of cards offered on the top of the deck");
        }

        public Object getValue(SPState state) { return state.upperCardRow.size(); }
    }

    class SPFeatureCardsOfferedBottom extends SPFeature {
        public SPFeatureCardsOfferedBottom() {
            super("cards_offered_bottom", "number of cards offered on the bottom of the deck");
        }

        public Object getValue(SPState state) { return state.lowerCardRow.size(); }
    }

    public static void main(String[] args) {
        new MaiNeEndScoreDiff();
    }
}


