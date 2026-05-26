import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.linalg.dataset.api.preprocessor.NormalizerStandardize;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.evaluation.regression.RegressionEvaluation;

import java.io.*;
import java.util.*;

public class MaiNePredRounds{

    private MultiLayerNetwork model;
    private NormalizerStandardize normalizer;
    private String modelFilename = "MaiNeRoundsRemaining.model";

    public void loadModel() throws IOException {
        File modelFile = new File(modelFilename);
        var pair = ModelSerializer.restoreMultiLayerNetworkAndNormalizer(modelFile, true);
        this.model = pair.getFirst();
        this.normalizer = (NormalizerStandardize) pair.getSecond();
    }

    public DataSet loadTestData(String testCsvFilename) throws IOException {
        List<double[]> featureList = new ArrayList<>();
        List<Double> labelList = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(testCsvFilename))) {
            br.readLine(); 
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split(",");
                double[] features = new double[parts.length - 1];
                for (int i = 0; i < features.length; i++) {
                    features[i] = Double.parseDouble(parts[i]);
                }
                featureList.add(features);
                labelList.add(Double.parseDouble(parts[parts.length - 1]));
            }
        }

        double[][] featureArray = featureList.toArray(new double[0][]);
        double[] labelArray = labelList.stream().mapToDouble(d -> d).toArray();

        var featuresNDArray = Nd4j.createFromArray(featureArray);
        var labelsNDArray = Nd4j.createFromArray(labelArray).reshape(labelArray.length, 1);

        return new DataSet(featuresNDArray, labelsNDArray);
    }

    public void testModel(String testCsvFilename) throws IOException {
        loadModel();

        DataSet testData = loadTestData(testCsvFilename);

        // Normalize test data using saved normalizer
        normalizer.transform(testData);

        var output = model.output(testData.getFeatures());

        RegressionEvaluation eval = new RegressionEvaluation(1);
        eval.eval(testData.getLabels(), output);

        System.out.printf("Test set evaluation:\nMAE=%.4f | MSE=%.4f | RMSE=%.4f%n",
            eval.meanAbsoluteError(0),
            eval.meanSquaredError(0),
            eval.rootMeanSquaredError(0));
    }

    public static void main(String[] args) throws IOException {
        MaiNePredRounds test = new MaiNePredRounds();
        test.testModel("rounds_remaining_test.csv");  
    }
}
