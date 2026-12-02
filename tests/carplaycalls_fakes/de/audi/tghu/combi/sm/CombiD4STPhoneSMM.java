package de.audi.tghu.combi.sm;

/* Test stand-in: the stock target lists of the eight transitions (K3663
 * CombiD4STPhoneSMMInitTransitions), shared arrays included, module 0. */
public class CombiD4STPhoneSMM extends carplaycallstest.FakeAbstractSMM {
    public CombiD4STPhoneSMM() {
        int[] t312 = {407, 333, 257, 333}, f312 = {64, 64, 0, 64};
        int[] t255 = {319, 285, 308, 307, 316, 313, 265, 258, 327, 305, 285};
        int[] f255 = {0, 64, 64, 64, 64, 64, 0, 64, 64, 64, 64};
        transTrgtStateList = new int[385][];
        transTrgtFlagList = new int[385][];
        transTrgtStateList[312] = t312; transTrgtStateList[313] = t312; transTrgtStateList[382] = t312;
        transTrgtFlagList[312] = f312; transTrgtFlagList[313] = f312; transTrgtFlagList[382] = f312;
        transTrgtStateList[255] = t255; transTrgtStateList[258] = t255; transTrgtStateList[268] = t255;
        transTrgtFlagList[255] = f255; transTrgtFlagList[258] = f255; transTrgtFlagList[268] = f255;
        transTrgtStateList[248] = new int[] {259, 319, 260};
        transTrgtFlagList[248] = new int[] {0, 0, 0};
        transTrgtStateList[242] = new int[] {278, 277};
        transTrgtFlagList[242] = new int[] {64, 64};
    }
}
