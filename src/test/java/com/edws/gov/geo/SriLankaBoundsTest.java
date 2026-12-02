package com.edws.gov.geo;

import com.edws.gov.geo.GeoMath.LatLng;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SriLankaBoundsTest {

    @Test
    void acceptsAPointInMirigama() {
        assertThat(SriLankaBounds.contains(7.2400714, 80.1451976)).isTrue();
        assertThat(SriLankaBounds.looksSwapped(7.2400714, 80.1451976)).isFalse();
    }

    @Test
    void spotsAPointWithLatitudeAndLongitudeSwapped() {
        assertThat(SriLankaBounds.contains(80.1451976, 7.2400714)).isFalse();
        assertThat(SriLankaBounds.looksSwapped(80.1451976, 7.2400714)).isTrue();
    }

    @Test
    void doesNotCallAPointFarAwaySwapped() {
        assertThat(SriLankaBounds.looksSwapped(51.5, -0.12)).isFalse();
    }

    @Test
    void surroundingBoxAddsTheMarginOnEverySide() {
        List<LatLng> box = GeoMath.surroundingBox(
                List.of(new LatLng(7.22, 80.13), new LatLng(7.25, 80.16), new LatLng(7.23, 80.15)), 0.02);

        assertThat(box).hasSize(4);
        assertThat(box.get(0).lat()).isCloseTo(7.20, within(0.000001));
        assertThat(box.get(0).lng()).isCloseTo(80.11, within(0.000001));
        assertThat(box.get(2).lat()).isCloseTo(7.27, within(0.000001));
        assertThat(box.get(2).lng()).isCloseTo(80.18, within(0.000001));
    }
}
