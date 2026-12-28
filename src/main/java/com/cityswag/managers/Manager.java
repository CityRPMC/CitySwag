package com.cityswag.managers;

import com.cityswag.CitySwag;

public abstract class Manager {

    protected final CitySwag plugin;

    protected Manager(CitySwag plugin) {
        this.plugin = plugin;
    }

    public abstract void setup() throws Exception;

    public void close() {}
}
