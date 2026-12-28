package com.olziedev.cityswag.managers;

import com.olziedev.cityswag.CitySwag;

public abstract class Manager {

    public final CitySwag plugin;

    public Manager(CitySwag plugin) {
        this.plugin = plugin;
    }

    public abstract void setup() throws Exception;

    public void close() {}
}
