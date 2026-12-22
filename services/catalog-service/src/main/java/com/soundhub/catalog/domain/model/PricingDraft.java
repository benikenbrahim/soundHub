package com.soundhub.catalog.domain.model;

import com.soundhub.catalog.domain.exception.InvalidTrackMetadataException;
import java.math.BigDecimal;
import java.util.Currency;

// Private planning settings, kept separate from personal playback entitlements.
public record PricingDraft(String currency, BigDecimal listening, Offer standard, Offer premium, Offer exclusive) {
    public record Offer(BigDecimal price, Integer inventory, boolean available) {}

    public PricingDraft {
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw new InvalidTrackMetadataException("Choose a currency.");
        }
        int decimals = Currency.getInstance(currency).getDefaultFractionDigits();
        if (listening != null) validatePrice(listening, decimals);
        validateOffer(standard, decimals);
        validateOffer(premium, decimals);
        validateOffer(exclusive, decimals);
        if (exclusive != null && exclusive.inventory() != 1) {
            throw new InvalidTrackMetadataException("Exclusive inventory must be one.");
        }
    }

    private static void validateOffer(Offer offer, int decimals) {
        if (offer == null) return;
        validatePrice(offer.price(), decimals);
        if (offer.inventory() == null || offer.inventory() < 1) {
            throw new InvalidTrackMetadataException("Inventory must be a positive whole number.");
        }
    }

    private static void validatePrice(BigDecimal price, int decimals) {
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > decimals
                || price.compareTo(new BigDecimal("1000000000")) >= 0) {
            throw new InvalidTrackMetadataException("Enter a positive price in the selected currency.");
        }
    }
}
