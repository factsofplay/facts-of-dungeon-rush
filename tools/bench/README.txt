HorizonBench: long runs of drops with a saved build, to choose Strategy.HORIZON_DROPS.
Compile with the app sources, the Android stubs and sim/ (BenchLoad uses Sim.Ctx), put the report's "build" JSON in
/tmp/build_report.json, then:  java com.factsofplay.dungeonrush.engine.HorizonBench <drops> <seeds> immortal:0,immortal:5000,ancient:0,...
Every config of a seed sees the same drops; the "vs first" columns are paired differences with their standard error.
