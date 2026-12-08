package com.warehouse.slotting.experiment.generator;
import com.warehouse.slotting.experiment.model.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class SyntheticDataGeneratorTest {
    private final SyntheticDataGenerator generator=new SyntheticDataGenerator();
    private ScenarioDefinition definition(ScenarioDefinition.Type type,ScenarioDefinition.Scale scale,long seed){return new ScenarioDefinition(type,scale,ScenarioDefinition.Purpose.TEST,seed,LocalDate.of(2026,1,1));}
    @Test void reproducible(){var d=definition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,42);var a=generator.generate(d);var b=generator.generate(d);assertEquals(a,b);assertEquals(generator.datasetHash(a),generator.datasetHash(b));assertNotEquals(generator.datasetHash(a),generator.datasetHash(generator.generate(definition(d.type(),d.scale(),43))));}
    @Test void allScenariosAndScales(){for(var type:ScenarioDefinition.Type.values())for(var scale:ScenarioDefinition.Scale.values()){var s=generator.generate(definition(type,scale,42));assertEquals(scale.locationCount,s.locations().size());assertEquals(scale.productCount,s.products().size());assertEquals(scale.arrivalCount,s.arrivals().size());assertTrue(s.demandHistory().stream().allMatch(e->e.quantity()>0&&e.date().isBefore(s.definition().startDate())));assertTrue(s.futureDemand().stream().allMatch(e->e.quantity()>0&&!e.date().isBefore(s.definition().startDate())&&!e.date().isAfter(s.definition().endDate())));assertDoesNotThrow(()->new SimulationState(s));for(int i=0;i<s.arrivals().size();i++){var b=s.arrivals().get(i);assertEquals(i+1,b.arrivalSeq());assertFalse(b.receivingDate().isAfter(s.definition().endDate()));if(i>0)assertFalse(b.receivingDate().isBefore(s.arrivals().get(i-1).receivingDate()));}}}
    @Test void calibratedVolumesAndPhysicalFeasibility(){
        for(var type:ScenarioDefinition.Type.values())for(var scale:ScenarioDefinition.Scale.values()){
            var s=generator.generate(definition(type,scale,42));var actual=generator.realizedParameters(s);
            assertEquals(type.initialUtilization,actual.get("initialUtilization"),.02);
            assertEquals(type.incomingVolumeRatio,actual.get("incomingVolumeRatio"),.02);
            for(var b:s.arrivals())assertTrue(s.locations().values().stream().anyMatch(l->l.volumeCapacityDm3().compareTo(b.volumeDm3())>=0&&l.maxWeightKg().compareTo(b.weightKg())>=0),b.code());
        }
    }
    @Test void isolatedState(){var s=generator.generate(definition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,42));var a=new SimulationState(s);var b=new SimulationState(s);for(var batch:s.initialStock()){long source=a.locationOf(batch.id());var target=s.locations().values().stream().filter(l->l.id()!=source&&a.freeVolume(l.id()).compareTo(batch.volumeDm3())>=0&&a.freeWeight(l.id()).compareTo(batch.weightKg())>=0).findFirst();if(target.isEmpty())continue;a.relocate(batch.id(),target.get().id());assertEquals(source,b.locationOf(batch.id()).longValue());assertEquals(source,s.initialPlacements().get(batch.id()).longValue());assertEquals(target.get().id(),a.locationOf(batch.id()).longValue());return;}fail("No suitable batch and target location found");}
    @Test void demandContainsMultiplePicks(){var s=generator.generate(definition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,42));assertTrue(s.demandHistory().stream().collect(java.util.stream.Collectors.groupingBy(e->e.productId()+":"+e.date(),java.util.stream.Collectors.counting())).values().stream().anyMatch(n->n>1));}


 @Test void allMediumTuningDatasetsCalibrated(){
  for(var type:ScenarioDefinition.Type.values())for(int i=1;i<=5;i++){
   var d=new ScenarioDefinition(type,ScenarioDefinition.Scale.MEDIUM,ScenarioDefinition.Purpose.TUNING,type.ordinal()*5+i,LocalDate.of(2026,1,1));var s=generator.generate(d);var a=generator.realizedParameters(s);
   assertEquals(type.initialUtilization,a.get("initialUtilization"),.02,d.code());assertEquals(type.incomingVolumeRatio,a.get("incomingVolumeRatio"),.02,d.code());assertEquals(type.shortShelfLifeRatio,a.get("shortShelfLifeRatio"),.05,d.code());
   for(var b:s.arrivals())assertTrue(s.locations().values().stream().anyMatch(l->l.volumeCapacityDm3().compareTo(b.volumeDm3())>=0&&l.maxWeightKg().compareTo(b.weightKg())>=0),d.code()+" "+b.code());
  }
 }

}
