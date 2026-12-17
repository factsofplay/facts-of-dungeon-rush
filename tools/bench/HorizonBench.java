package com.factsofplay.dungeonrush.engine;
import java.util.*;
/**
 * Long runs of drops at forge 75 with the maintainer's build. Every run of a seed sees the SAME drops (rolled with Ancient and
 * Immortal kept; with "immortal" the Ancients are sold), so horizons and filters are compared pairwise.
 * Decisions: the DPS x EHP score (Evaluator.TIE, rarity tie rule), overturned by the look-ahead with H drops.
 */
public class HorizonBench {
  static final int M = 400;
  public static void main(String[] a) throws Exception {
    Build b0 = com.factsofplay.dungeonrush.BenchLoad.load(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/tmp/build_report.json"))));
    int drops = Integer.parseInt(a[0]), seeds = Integer.parseInt(a[1]);
    String[] configs = a[2].split(",");   // ancient:H or immortal:H
    DropModel.Settings roll = settings(true);
    double s0 = Evaluator.score(b0.stats(), 0);
    RefSet ref = RefSet.of(b0);
    double[][] avg = new double[configs.length][seeds], fin = new double[configs.length][seeds], win = new double[configs.length][seeds];
    int[] ov = new int[configs.length], tk = new int[configs.length];
    for (int c = 0; c < configs.length; c++) {
      boolean ancient = configs[c].startsWith("ancient");
      int H = Integer.parseInt(configs[c].split(":")[1]);
      DropModel.Settings s = settings(ancient);
      double kept = ancient ? 0.1032 : 0.0032;
      int h = (int) Math.round(H * kept);
      for (int seed = 0; seed < seeds; seed++) {
        Build b = b0.copy();
        Random rng = new Random(1000 + seed), prng = new Random(5000 + seed);
        List<Strategy.PoolItem> pool = null; String poolKey = null;
        double cur = s0, area = 0;
        for (int d = 0; d < drops; d++) {
          Strategy.PoolItem p = DropModel.sample(b, roll, rng);
          if (p != null && (ancient || ItemMath.tier(p.item.rarity) >= 8) && Strategy.usable(p, b.weaponType())) {
            Item left = b.items.get(p.slot), right = p.item;
            Build br = b.copy(); br.items.put(p.slot, right);
            double sl = cur, sr = Evaluator.score(br.stats(), 0);
            Evaluator.Pick pick = sr > sl * (1 + Evaluator.TIE) ? Evaluator.Pick.RIGHT : sl > sr * (1 + Evaluator.TIE) ? Evaluator.Pick.LEFT : Evaluator.Pick.TIE;
            if (pick == Evaluator.Pick.TIE) {
              int tl = ItemMath.tier(left.rarity), tr = ItemMath.tier(right.rarity);
              if (tl >= 0 && (tr > tl || (tr == tl && left.level > 0 && right.level > left.level))) pick = Evaluator.Pick.RIGHT;
            }
            if (h > 0) {
              String key = b.items.toString();
              if (!key.equals(poolKey)) { pool = DropModel.pool(b, s, M, prng.nextLong()); poolKey = key; }
              Strategy.Outlook L = Strategy.outlook(b, p.slot, left, 0, pool, h), R = Strategy.outlook(b, p.slot, right, 0, pool, h);
              if (pick != Evaluator.Pick.RIGHT && Strategy.overturn(R, L)) { pick = Evaluator.Pick.RIGHT; ov[c]++; }
              else if (pick == Evaluator.Pick.RIGHT && Strategy.overturn(L, R)) { pick = Evaluator.Pick.LEFT; ov[c]++; }
            }
            if (pick == Evaluator.Pick.RIGHT) { b = br; cur = sr; tk[c]++; }
          }
          area += cur;
        }
        avg[c][seed] = area / drops / s0; fin[c][seed] = cur / s0; win[c][seed] = ref.win(PvpSim.of(b));
      }
      System.out.printf("%-16s (%4d PO): avg x%.4f, final x%.4f, final win %.2f%%, takes %.1f, overturns %.2f   | vs first: avg %+.4f ±%.4f, final %+.4f ±%.4f, win %+.2f ±%.2f%n",
          configs[c], h, mean(avg[c]), mean(fin[c]), mean(win[c]) * 100, tk[c] / (double) seeds, ov[c] / (double) seeds,
          md(avg[c], avg[0]), se(avg[c], avg[0]), md(fin[c], fin[0]), se(fin[c], fin[0]), md(win[c], win[0]) * 100, se(win[c], win[0]) * 100);
    }
  }
  static DropModel.Settings settings(boolean ancient) {
    DropModel.Settings s = new DropModel.Settings();
    s.forgeLevel = 75; s.maxLevel = 108; s.forgeKnown = true; s.maxKnown = true;
    s.keepTiers = ancient ? DropModel.range(7, 9) : DropModel.range(8, 9);
    return s;
  }
  static double mean(double[] x) { double s = 0; for (double v : x) s += v; return s / x.length; }
  static double md(double[] x, double[] y) { double s = 0; for (int i = 0; i < x.length; i++) s += x[i] - y[i]; return s / x.length; }
  static double se(double[] x, double[] y) { double m = md(x, y), v = 0; for (int i = 0; i < x.length; i++) v += Math.pow(x[i] - y[i] - m, 2); return Math.sqrt(v / Math.max(1, x.length - 1) / x.length); }
}
