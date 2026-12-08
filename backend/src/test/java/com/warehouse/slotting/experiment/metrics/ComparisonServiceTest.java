package com.warehouse.slotting.experiment.metrics;
import org.junit.jupiter.api.Test;import java.util.*;import static org.junit.jupiter.api.Assertions.*;
class ComparisonServiceTest {@Test void sampleStatistics(){var s=new ComparisonService().summarize(List.of(2.0,4.0,6.0));assertEquals(4.0,s.mean(),1e-9);assertEquals(2.0,s.sampleSd(),1e-9);assertNull(new ComparisonService().summarize(List.of(1.0)).sampleSd());assertFalse(new ComparisonService().compare(List.of()).valid());}

 private List<ComparisonService.Observation> dataset(double distance,long moves,double utilization,long violations){
  var rows=new ArrayList<ComparisonService.Observation>();
  for(var type:com.warehouse.slotting.experiment.model.ScenarioDefinition.Type.values())for(int i=0;i<10;i++){
   var d=new com.warehouse.slotting.experiment.model.ScenarioDefinition(type,com.warehouse.slotting.experiment.model.ScenarioDefinition.Scale.MEDIUM,com.warehouse.slotting.experiment.model.ScenarioDefinition.Purpose.VALIDATION,101+10*type.ordinal()+i,java.time.LocalDate.of(2026,1,1));
   for(String key:List.of("nearest_feasible","pick_frequency","weighted_score")){
    boolean w=key.equals("weighted_score");
    rows.add(new ComparisonService.Observation(d,key,new KpiCalculator.Metrics(w?distance:100.0,w?moves:10,w?utilization:60.0,w?violations:0,80.0,100.0,990,10,java.math.BigDecimal.TEN,10,1,Map.of())));
   }
  }return rows;
 }
 @Test void achieved(){var c=new ComparisonService().compare(dataset(90,8,65,0));assertTrue(c.valid());assertEquals(ComparisonService.Outcome.ACHIEVED,c.outcome());}
 @Test void partialWithTradeoff(){var c=new ComparisonService().compare(dataset(90,12,60,0));assertTrue(c.valid());assertEquals(ComparisonService.Outcome.PARTIALLY_ACHIEVED,c.outcome());assertFalse(c.notes().isEmpty());}
 @Test void noImprovement(){var c=new ComparisonService().compare(dataset(100,10,60,0));assertTrue(c.valid());assertEquals(ComparisonService.Outcome.NOT_ACHIEVED,c.outcome());}
 @Test void violationInvalidates(){assertFalse(new ComparisonService().compare(dataset(90,8,65,1)).valid());}
 @Test void missingOrDuplicateRunInvalidates(){var rows=dataset(90,8,65,0);rows.remove(0);assertFalse(new ComparisonService().compare(rows).valid());rows.add(rows.get(0));assertFalse(new ComparisonService().compare(rows).valid());}

 @Test
 void shortLifeRegressionAgainstEitherBaselinePreventsAchieved() {
  var rows = dataset(90, 8, 65, 0).stream().map(row -> {
   if (!row.strategy().equals("pick_frequency")) return row;
   var m = row.metrics();
   return new ComparisonService.Observation(row.scenario(), row.strategy(),
       new KpiCalculator.Metrics(m.kpi1(), m.kpi2(), m.kpi3(), m.kpi4(), 85.0, m.si2(),
           m.accepted(), m.rejected(), m.rejectedVolume(), m.shortLifeCount(),
           m.runtimeMs(), m.checkpointUtilization()));
  }).toList();

  var result = new ComparisonService().compare(rows);
  assertTrue(result.valid());
  assertEquals(ComparisonService.Outcome.PARTIALLY_ACHIEVED, result.outcome());
  assertTrue(result.notes().contains("S3 SI1 worse than pick_frequency"));
  assertFalse(result.notes().contains("S3 SI1 worse than nearest_feasible"));
 }
}
