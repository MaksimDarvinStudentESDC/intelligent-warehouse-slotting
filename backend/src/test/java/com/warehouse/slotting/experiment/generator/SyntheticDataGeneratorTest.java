package com.warehouse.slotting.experiment.generator;
import com.warehouse.slotting.experiment.model.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class SyntheticDataGeneratorTest {
    private final SyntheticDataGenerator generator=new SyntheticDataGenerator();
    private ScenarioDefinition definition(ScenarioDefinition.Type type,ScenarioDefinition.Scale scale,long seed){return new ScenarioDefinition(type,scale,ScenarioDefinition.Purpose.TEST,seed,LocalDate.of(2026,1,1));}
    @Test void reproducible(){var d=definition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,42);var a=generator.generate(d);var b=generator.generate(d);assertEquals(a,b);assertEquals(generator.datasetHash(a),generator.datasetHash(b));assertNotEquals(generator.datasetHash(a),generator.datasetHash(generator.generate(definition(d.type(),d.scale(),43))));}
    @Test void allScenariosAndScales(){for(var type:ScenarioDefinition.Type.values())for(var scale:ScenarioDefinition.Scale.values()){var s=generator.generate(definition(type,scale,42));assertEquals(scale.locationCount,s.locations().size());assertEquals(scale.productCount,s.products().size());assertEquals(scale.arrivalCount,s.arrivals().size());assertEquals(90*scale.productCount,s.demandHistory().size());assertEquals(7*scale.productCount,s.futureDemand().size());assertDoesNotThrow(()->new SimulationState(s));for(int i=0;i<s.arrivals().size();i++){var b=s.arrivals().get(i);assertEquals(i+1,b.arrivalSeq());assertFalse(b.receivingDate().isAfter(s.definition().endDate()));if(i>0)assertFalse(b.receivingDate().isBefore(s.arrivals().get(i-1).receivingDate()));}}}
    @Test void isolatedState(){var s=generator.generate(definition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,42));var a=new SimulationState(s);var b=new SimulationState(s);var batch=s.initialStock().getFirst();long source=a.locationOf(batch.id());var target=s.locations().values().stream().filter(l->l.id()!=source&&a.freeVolume(l.id()).compareTo(batch.volumeDm3())>=0&&a.freeWeight(l.id()).compareTo(batch.weightKg())>=0).findFirst().orElseThrow();a.relocate(batch.id(),target.id());assertEquals(source,b.locationOf(batch.id()).longValue());assertEquals(source,s.initialPlacements().get(batch.id()).longValue());assertEquals(target.id(),a.locationOf(batch.id()).longValue());}
}
