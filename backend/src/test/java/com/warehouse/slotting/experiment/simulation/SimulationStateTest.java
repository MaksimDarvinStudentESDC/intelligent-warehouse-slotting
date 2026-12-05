package com.warehouse.slotting.experiment.simulation;
import com.warehouse.slotting.experiment.generator.SyntheticDataGenerator;
import com.warehouse.slotting.experiment.model.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class SimulationStateTest {
    @Test void independentStatesAndCapacity(){
        var snapshot=new SyntheticDataGenerator().generate(new ScenarioDefinition(ScenarioDefinition.Type.S1,ScenarioDefinition.Scale.SMALL,ScenarioDefinition.Purpose.TEST,42,LocalDate.of(2026,1,1)));
        var a=new SimulationState(snapshot);var b=new SimulationState(snapshot);var adapter=new SimulationAdapter();
        var groups=adapter.groups(a);
        var batch=snapshot.arrivals().stream().filter(x->snapshot.locations().values().stream().anyMatch(l->adapter.reasons(a,x,l,groups).isEmpty())).findFirst().orElseThrow();
        var loc=snapshot.locations().values().stream().filter(l->adapter.reasons(a,batch,l,groups).isEmpty()).findFirst().orElseThrow();
        var before=b.freeVolume(loc.id());a.place(batch,loc.id());
        assertNull(b.locationOf(batch.id()));assertEquals(before,b.freeVolume(loc.id()));
        assertEquals(0,before.subtract(batch.volumeDm3()).compareTo(a.freeVolume(loc.id())));
        assertThrows(IllegalArgumentException.class,()->a.place(batch,loc.id()));
    }
}
