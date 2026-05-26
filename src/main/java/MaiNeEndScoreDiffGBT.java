// import java.io.*;
// import java.util.*;

// // Smile-specific imports
// import smile.regression.GradientTreeBoost;
// import smile.regression.GradientTreeBoost.Loss;
// import smile.io.Read; 

// public class MaiNeEndScoreDiffGBT implements Serializable { // Implement Serializable for IO

//     // Model variables
//     String modelFilename = "MaiNeEndScoreDiffGBT.model";
//     private GradientTreeBoost model; 
//     ArrayList<SPFeature> features;

//     // --- Constructor and Initialization ---

//     public MaiNeEndScoreDiffGBT() {
//         System.out.println("Starting MaiNeEndScoreDiffGBT ...");
//         // ... (Feature definition remains the same) ...
//         features = new ArrayList<>();
//         features.add(new SPFeatureCurrentRound());
//         // ... add all other 30 feature definitions here ...
//         features.add(new SPFeatureCardsOfferedBottom());

//         initializeModel();
//     }

//     private void initializeModel() {
//         File modelFile = new File(modelFilename);
//         if (!modelFile.exists()) {
//             System.out.println("Model file does not exist. Generating model...");
//             learnModel();
//         }

//         try {
//             // Use Smile's IO utility to restore the model object
//             this.model = (GradientTreeBoost) smile.io.Read.read(modelFile.getPath());
//             System.out.println("GBT Model loaded from " + modelFilename);
//         } catch (IOException | ClassNotFoundException e) {
//             System.err.println("Error loading GBT model.");
//             e.printStackTrace();
//         }
//     }

//     // --- Data Generation Methods (Same as before, ensuring 'score_difference' target) ---
//     // (Omitted for brevity, but they should be included here)

//     // --- Training Method (GBT Implementation) ---

//     public void learnModel() {
//         String trainingDataFile = "score_diff.csv";
//         List<double[]> Xlist = new ArrayList<>();
//         List<Double> ylist = new ArrayList<>();

//         // 1. Load Data into raw Java Arrays
//         try (BufferedReader br = new BufferedReader(new FileReader(trainingDataFile))) {
//             br.readLine(); // Skip header
//             String line;
//             while ((line = br.readLine()) != null) {
//                 String[] parts = line.split(",");
//                 double[] row = new double[parts.length - 1];
//                 for (int i = 0; i < row.length; i++) row[i] = Double.parseDouble(parts[i]);
//                 Xlist.add(row);
//                 ylist.add(Double.parseDouble(parts[parts.length - 1]));
//             }
//         } catch (IOException e) {
//             e.printStackTrace();
//             return;
//         }

//         double[][] X = new double[Xlist.size()][];
//         for (int i = 0; i < Xlist.size(); i++) {
//             X[i] = Xlist.get(i);
//         }
//         double[] y = ylist.stream().mapToDouble(d -> d).toArray(); // Target: Score Difference

//         if (X.length == 0) {
//             System.err.println("No training data loaded.");
//             return;
//         }

//         // 2. Configure and Train the GBT Model (Regression)
        
//         // Define hyper-parameters (tune these values for best performance)
//         int nTrees = 500;
//         double shrinkage = 0.05; // Learning rate
//         int maxDepth = 8;
//         int nodeSize = 5; // Minimum samples required to split a node

//         System.out.printf("\nStarting GBT training (%d trees)...", nTrees);
        
//         // Train the GBT model using the static fit method
//         this.model = GradientTreeBoost.fit(
//             X, 
//             y, 
//             nTrees, 
//             maxDepth, 
//             nodeSize, 
//             shrinkage, 
//             0.7, // Subsample rate (stochastic GBT)
//             Loss.LeastSquares // Loss function for regression
//         );
        
//         System.out.println("\nGBT Training complete.");

//         // 3. Save the Model
//         try {
//             smile.io.Write.write(this.model, modelFilename);
//             System.out.println("GBT Model saved to " + modelFilename);
//         } catch (IOException e) {
//             System.err.println("Error saving GBT model: " + e.getMessage());
//             e.printStackTrace();
//         }
        
//         // ... (Optional: Delete training data file) ...
//     }

//     // --- Prediction Method (Fast Inference) ---

//     public double predictScoreDifference(SPState state) {
//         if (model == null) {
//             System.err.println("Error: Model is not initialized or loaded.");
//             return Double.NaN; 
//         }

//         // 1. Extract Features into standard double array
//         ArrayList<Object> featureValues = getFeatureValues(state);
//         double[] inputFeatures = new double[featureValues.size()];

//         for (int i = 0; i < featureValues.size(); i++) {
//             // Note: Since GBT doesn't require normalization, prediction is very clean.
//             inputFeatures[i] = ((Number) featureValues.get(i)).doubleValue();
//         }
//         public class MaiNeEndScoreDiffGBT {
    
//         }
        
//         // 2. Predict using the GBT model's simple predict method
//         return model.predict(inputFeatures);
//     }
    
//     // --- Feature Classes (Must be included here) ---
//     // (You must define all your SPFeature inner classes here as they were in the original file)
//     // Example:
//     // class SPFeatureCurrentRound extends SPFeature { ... }
//     // class SPFeatureMinDeckSize extends SPFeature { ... }

//     // ... (rest of the class definitions) ...
// }