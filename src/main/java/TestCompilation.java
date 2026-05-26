import java.util.List;

public class TestCompilation {
    public static void main(String[] args) {
        // Test if FixedAlphaZeroPlayer.ActionResult is accessible
        FixedAlphaZeroPlayer.ActionResult result = null;
        System.out.println("ActionResult type: " + (result == null ? "null" : "ok"));
        
        // Test if MCTSNode.ActionProb is accessible
        MCTSNode.ActionProb prob = null;
        System.out.println("ActionProb type: " + (prob == null ? "null" : "ok"));
        
        System.out.println("Compilation successful!");
    }
}