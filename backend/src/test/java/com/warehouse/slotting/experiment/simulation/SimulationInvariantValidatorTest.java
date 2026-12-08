package com.warehouse.slotting.experiment.simulation;
import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.model.*;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SimulationInvariantValidatorTest {
 @Test void detectsMissingArrivalAccounting(){var s=new SyntheticDataGenerator().generate(new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.MICRO,ScenarioDefinition.Purpose.TEST,42,LocalDate.of(2026,1,1)));var state=new SimulationState(s);var v=new SimulationInvariantValidator();assertTrue(v.validate(state,List.of(),0).isEmpty());assertFalse(v.validate(state,List.of(),1).isEmpty());}
}
