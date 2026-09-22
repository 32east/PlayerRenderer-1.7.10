package com.playerrenderer.config.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleOptionTest {
    private static SimpleNumericOption<Double> ranged() {
        return new SimpleNumericOption<>("t:c", "t:ranged", 0.5, 0.0, 1.0);
    }

    @Test
    void setValueReportsWhetherItChanged() {
        SimpleOption<String> option = new SimpleOption<>("t:c", "t:name", "");
        assertTrue(option.isValueDefault());
        assertTrue(option.setValue("Steve"));
        assertFalse(option.setValue("Steve"));
        assertEquals("Steve", option.getValue());
        assertFalse(option.isValueDefault());
    }

    @Test
    void nullIsRefused() {
        SimpleOption<String> option = new SimpleOption<>("t:c", "t:name", "a");
        assertFalse(option.setValue(null));
        assertEquals("a", option.getValue());
    }

    @Test
    void outOfRangeKeepsTheOldValue() {
        SimpleNumericOption<Double> option = ranged();
        assertTrue(option.setValue(0.75));
        assertFalse(option.setValue(1.5));
        assertEquals(0.75, option.getValue());
        assertFalse(option.setValue(-0.001));
        assertEquals(0.75, option.getValue());
    }

    @Test
    void boundsAreInclusive() {
        SimpleNumericOption<Double> option = ranged();
        assertTrue(option.setValue(1.0));
        assertTrue(option.setValue(0.0));
    }

    @Test
    void notANumberIsRefused() {
        SimpleNumericOption<Double> option = ranged();
        assertFalse(option.setValue(Double.NaN));
        assertEquals(0.5, option.getValue());
    }

    @Test
    void integerRange() {
        SimpleNumericOption<Integer> option = new SimpleNumericOption<>("t:c", "t:int", 2, 0, 15);
        assertTrue(option.setValue(15));
        assertFalse(option.setValue(16));
        assertEquals(15, option.getValue());
    }

    @Test
    void badConstructionFails() {
        assertThrows(IllegalArgumentException.class, () -> new SimpleNumericOption<>("t:c", "t:x", 0.5, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new SimpleNumericOption<>("t:c", "t:x", 2.0, 0.0, 1.0));
    }
}
