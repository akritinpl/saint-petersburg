import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.DenseLayer;
import org.deeplearning4j.nn.conf.layers.OutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;

import java.io.File;

public class SPNetwork {
    private MultiLayerNetwork policyNetwork;
    private MultiLayerNetwork valueNetwork;
    private int stateSize;
    private int actionSize;
    
    public SPNetwork(int stateSize, int actionSize) {
        this.stateSize = stateSize;
        this.actionSize = actionSize;
        
        // Build policy network
        this.policyNetwork = buildPolicyNetwork();
        
        // Build value network
        this.valueNetwork = buildValueNetwork();
    }
    
    private MultiLayerNetwork buildPolicyNetwork() {
        MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
            .seed(123)
            .weightInit(WeightInit.XAVIER)
            .updater(new Adam(0.001))
            .list()
            .layer(new DenseLayer.Builder()
                .nIn(stateSize)
                .nOut(256)
                .activation(Activation.RELU)
                .build())
            .layer(new DenseLayer.Builder()
                .nIn(256)
                .nOut(256)
                .activation(Activation.RELU)
                .build())
            .layer(new DenseLayer.Builder()
                .nIn(256)
                .nOut(128)
                .activation(Activation.RELU)
                .build())
            .layer(new OutputLayer.Builder(LossFunctions.LossFunction.MCXENT)
                .nIn(128)
                .nOut(actionSize)
                .activation(Activation.SOFTMAX)
                .build())
            .build();
        
        MultiLayerNetwork network = new MultiLayerNetwork(conf);
        network.init();
        return network;
    }
    
    private MultiLayerNetwork buildValueNetwork() {
        MultiLayerConfiguration conf = new NeuralNetConfiguration.Builder()
            .seed(123)
            .weightInit(WeightInit.XAVIER)
            .updater(new Adam(0.001))
            .list()
            .layer(new DenseLayer.Builder()
                .nIn(stateSize)
                .nOut(256)
                .activation(Activation.RELU)
                .build())
            .layer(new DenseLayer.Builder()
                .nIn(256)
                .nOut(256)
                .activation(Activation.RELU)
                .build())
            .layer(new DenseLayer.Builder()
                .nIn(256)
                .nOut(128)
                .activation(Activation.RELU)
                .build())
            .layer(new OutputLayer.Builder(LossFunctions.LossFunction.MSE)
                .nIn(128)
                .nOut(1)
                .activation(Activation.TANH)
                .build())
            .build();
        
        MultiLayerNetwork network = new MultiLayerNetwork(conf);
        network.init();
        return network;
    }
    
    public NetworkOutput predict(INDArray stateVector) {
        INDArray policyOutput = policyNetwork.output(stateVector);
        INDArray valueOutput = valueNetwork.output(stateVector);
        
        return new NetworkOutput(policyOutput, valueOutput.getDouble(0));
    }
    
    public void trainPolicy(INDArray states, INDArray targetPolicies) {
        policyNetwork.fit(states, targetPolicies);
    }
    
    public void trainValue(INDArray states, INDArray targetValues) {
        valueNetwork.fit(states, targetValues);
    }
    
    public void save(String policyPath, String valuePath) throws Exception {
        policyNetwork.save(new File(policyPath));
        valueNetwork.save(new File(valuePath));
    }
    
    public void load(String policyPath, String valuePath) throws Exception {
        policyNetwork = MultiLayerNetwork.load(new File(policyPath), true);
        valueNetwork = MultiLayerNetwork.load(new File(valuePath), true);
    }
    
    public static class NetworkOutput {
        public final INDArray policy;
        public final double value;
        
        public NetworkOutput(INDArray policy, double value) {
            this.policy = policy;
            this.value = value;
        }
    }
}