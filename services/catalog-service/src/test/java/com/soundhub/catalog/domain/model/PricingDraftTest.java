package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class PricingDraftTest {
    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "4.999"})
    void rejectsInvalidPrices(String amount) {
        assertThrows(InvalidTrackMetadataException.class,
                () -> new PricingDraft("USD", new BigDecimal(amount), null, null, null));
    }

    @Test
    void permitsMultipleStandardUnitsButOnlyOneExclusive() {
        var multiple = new PricingDraft.Offer(BigDecimal.TEN, 2, true);
        var single = new PricingDraft.Offer(BigDecimal.TEN, 1, false);
        var draft = new PricingDraft("USD", null, multiple, multiple, single);
        assertFalse(draft.exclusive().available());
        assertThrows(InvalidTrackMetadataException.class, () -> new PricingDraft("USD", null, null, null, multiple));
    }

    @Test
    void disallowsEmptyInventory() {
        var empty = new PricingDraft.Offer(BigDecimal.ONE, 0, true);
        assertThrows(InvalidTrackMetadataException.class, () -> new PricingDraft("EUR", null, empty, null, null));
    }
}
