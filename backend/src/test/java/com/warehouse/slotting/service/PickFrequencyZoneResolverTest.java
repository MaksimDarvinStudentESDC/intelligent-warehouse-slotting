package com.warehouse.slotting.service;

import com.warehouse.slotting.entity.*;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PickFrequencyZoneResolverTest {
    @Test void shouldResolveEveryAbcTargetAndNormalizeInput() {
        assertAll("ABC target mapping",
                () -> assertEquals(Optional.of(AccessTier.FAST), PickFrequencyZoneResolver.resolveTargetTier("A")),
                () -> assertEquals(Optional.of(AccessTier.MIDDLE), PickFrequencyZoneResolver.resolveTargetTier("B")),
                () -> assertEquals(Optional.of(AccessTier.REMAINING), PickFrequencyZoneResolver.resolveTargetTier("C")),
                () -> assertEquals(Optional.of(AccessTier.FAST), PickFrequencyZoneResolver.resolveTargetTier(" a ")));
    }
    @Test void shouldReturnEmptyWhenClassificationIsMissing() {
        for (String abc : new String[]{null, "", "   "})
            assertTrue(PickFrequencyZoneResolver.resolveTargetTier(abc).isEmpty());
    }
    @Test void shouldRejectInvalidAbcClassification() {
        assertThrows(IllegalArgumentException.class, () -> PickFrequencyZoneResolver.resolveTargetTier("D"));
    }
    private Location location(AccessTier picking, AccessTier shipping) {
        Location location = mock(Location.class);
        Zone zone = mock(Zone.class);
        when(location.getZone()).thenReturn(zone);
        when(zone.getTierToPicking()).thenReturn(picking);
        when(zone.getTierToShipping()).thenReturn(shipping);
        return location;
    }
    @Test void shouldResolveAccessTierForBothOutboundFlows() {
        var candidate = location(AccessTier.FAST, AccessTier.MIDDLE);
        assertAll("Outbound flow tiers",
                () -> assertEquals(AccessTier.FAST, PickFrequencyZoneResolver.resolveLocationTier(candidate, OutboundFlow.PICKING)),
                () -> assertEquals(AccessTier.MIDDLE, PickFrequencyZoneResolver.resolveLocationTier(candidate, OutboundFlow.SHIPPING)));
    }
    @Test void shouldDistinguishMatchingAndNonMatchingTargetTiers() {
        var candidate = location(AccessTier.FAST, AccessTier.MIDDLE);
        assertAll("Target match",
                () -> assertTrue(PickFrequencyZoneResolver.matchesTargetTier(candidate, OutboundFlow.PICKING, AccessTier.FAST)),
                () -> assertFalse(PickFrequencyZoneResolver.matchesTargetTier(
                        location(AccessTier.REMAINING, AccessTier.MIDDLE), OutboundFlow.PICKING, AccessTier.FAST)));
    }
    @Test void shouldRejectMissingLocationTier() {
        assertThrows(NullPointerException.class, () -> PickFrequencyZoneResolver.resolveLocationTier(location(null, null), OutboundFlow.PICKING));
    }
}
