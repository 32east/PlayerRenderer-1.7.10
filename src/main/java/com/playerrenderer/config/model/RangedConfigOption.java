package com.playerrenderer.config.model;

public interface RangedConfigOption<T extends Comparable<T>> extends ConfigOption<T> {
    T getMax();

    T getMin();
}
