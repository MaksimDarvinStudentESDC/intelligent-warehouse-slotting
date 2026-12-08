package com.warehouse.slotting.experiment.simulation;
import com.warehouse.slotting.experiment.generator.*;import com.warehouse.slotting.experiment.model.*;import java.time.*;import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;
class RelocationPolicyTest {@Test void finalCheckpointAndCap(){var s=new SyntheticDataGenerator().generate(new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.MICRO,ScenarioDefinition.Purpose.TEST,42,LocalDate.of(2026,1,1)));var r=new SimulationEngine().run(s,ExperimentConfig.defaults("test"),"nearest_feasible");assertEquals(1,r.checkpoints().size());assertEquals(10,r.checkpoints().get(0).processedArrivals());assertTrue(r.checkpoints().get(0).completedRelocations()<=10);assertTrue(r.isValid());}

 @Test void actualRelocationConservesVolumeAndWeight(){
  var d=LocalDate.of(2026,1,1);var def=new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.MICRO,ScenarioDefinition.Purpose.TEST,42,d);
  var p=new WarehouseSnapshot.Product(1,"P","P",100,100,100,java.math.BigDecimal.ONE,null,null,com.warehouse.slotting.entity.OutboundFlow.PICKING);
  var locs=new java.util.TreeMap<Long,WarehouseSnapshot.Location>();
  for(long i=1;i<=2;i++){var tier=i==1?com.warehouse.slotting.entity.AccessTier.REMAINING:com.warehouse.slotting.entity.AccessTier.FAST;locs.put(i,new WarehouseSnapshot.Location(i,"L"+i,i,com.warehouse.slotting.entity.ZoneType.STORAGE,java.math.BigDecimal.valueOf(100),java.math.BigDecimal.valueOf(100),1000,1000,1000,java.math.BigDecimal.TEN,java.math.BigDecimal.TEN,java.math.BigDecimal.TEN,tier,tier,true));}
  var b=new WarehouseSnapshot.Batch(1,"B",1,20,java.math.BigDecimal.valueOf(20),java.math.BigDecimal.valueOf(20),d.minusDays(1),d.plusDays(10),0);
  var snap=new WarehouseSnapshot(def,java.util.Map.of(1L,p),locs,java.util.List.of(b),java.util.Map.of(1L,1L),java.util.List.of(),java.util.List.of(),java.util.List.of(),java.util.Set.of());
  var state=new SimulationState(snap);var ops=new java.util.ArrayList<SimulationResult.Operation>();
  var cp=new RelocationPolicy().apply(state,java.util.Map.of(1L,new SimulationAdapter.Classes("A","X")),ExperimentConfig.defaults("test"),1,0,ops);
  assertEquals(1,cp.completedRelocations());assertEquals(2L,state.locationOf(1).longValue());assertEquals(1,ops.size());assertEquals(SimulationResult.OperationType.RELOCATION,ops.get(0).type());assertEquals(0,state.occupiedVolume(1).signum());assertEquals(0,state.occupiedWeight(1).signum());assertEquals(0,b.volumeDm3().compareTo(state.occupiedVolume(2)));assertEquals(0,b.weightKg().compareTo(state.occupiedWeight(2)));assertTrue(new SimulationInvariantValidator().validate(state,ops,0).isEmpty());
 }

}
