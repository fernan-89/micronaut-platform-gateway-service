package com.thinklab;

import com.thinklab.kit.startup.ServiceLauncher;

/** Starts the service the way every service of the platform starts (kit ADR-013). */
public class Application {

    public static void main(String[] args) {
        ServiceLauncher.run(Application.class, args);
    }
}
