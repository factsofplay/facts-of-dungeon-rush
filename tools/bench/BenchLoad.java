package com.factsofplay.dungeonrush;
public class BenchLoad {
  public static com.factsofplay.dungeonrush.engine.Build load(String json){
    Sim.Ctx c=new Sim.Ctx();
    c.getSharedPreferences("factsofplay",0).edit().putString("build_v1",json).putInt("moveMasteryPct",120).apply();
    return Store.load(c);
  }
}
