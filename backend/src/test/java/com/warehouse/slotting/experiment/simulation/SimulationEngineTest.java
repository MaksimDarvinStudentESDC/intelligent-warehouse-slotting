package com.warehouse.slotting.experiment.simulation;
import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.model.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class SimulationEngineTest {
    @Test void allStrategiesAreDeterministicAndProcessEveryArrival(){
        var snapshot=new SyntheticDataGenerator().generate(new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,ScenarioDefinition.Purpose.TEST,42,LocalDate.of(2026,1,1)));
        var config=ExperimentConfig.defaults("test");var engine=new SimulationEngine();
        var first=engine.runAll(snapshot,config);var second=engine.runAll(snapshot,config);
        assertEquals(3,first.size());
        for(int i=0;i<3;i++){
            var a=first.get(i);var b=second.get(i);
            assertEquals(200,a.operations().size());assertEquals(200,a.recommendationRequests());
            assertEquals(a.operations(),b.operations());assertEquals(a.finalPlacements(),b.finalPlacements());
            assertTrue(a.isValid());assertEquals(a.rankedResponses(),a.explainedResponses());
            assertTrue(a.rankedResponses()>0);
        }
    }
    @Test void unknownStrategyRejected(){
        var snapshot=new SyntheticDataGenerator().generate(new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.MICRO,ScenarioDefinition.Purpose.TEST,42,LocalDate.of(2026,1,1)));
        assertThrows(IllegalArgumentException.class,()->new SimulationEngine().run(snapshot,ExperimentConfig.defaults("test"),"unknown"));
    }
}
