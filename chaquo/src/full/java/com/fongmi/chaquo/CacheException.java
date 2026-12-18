package com.fongmi.chaquo;

import androidx.annotation.Keep;

import com.chaquo.python.PyObject;

/** Carries a python loader failure across the Java cache boundary. */
@Keep
public final class CacheException extends RuntimeException {

    private final PyObject error;

    public CacheException(PyObject error) {
        this.error = error;
    }

    @Keep
    public PyObject error() {
        return error;
    }
}
