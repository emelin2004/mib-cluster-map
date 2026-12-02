package carplaycallstest;

/* The members of AbstractSMM that CarPlayCalls / Retarget use. */
public abstract class FakeAbstractSMM {
    protected int[][] transTrgtStateList;
    protected int[][] transTrgtFlagList;
    public final java.util.Vector events = new java.util.Vector();

    protected final int id2ArrayIdx(int n) {
        return n;
    }

    public void fireEvent(int e) {
        events.addElement(String.valueOf(e));
    }

    public int[] targets(int t) {
        return transTrgtStateList[t];
    }

    public int[] flags(int t) {
        return transTrgtFlagList[t];
    }
}
