package net.paulem.epitaph.common;

import net.paulem.epitaph.common.wrapper.LoggerWrapper;

public interface Epitaph<T> {
    T get();

    LoggerWrapper logger();
}
