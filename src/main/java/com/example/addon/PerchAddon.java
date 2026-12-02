package com.example.addon;

import com.example.addon.modules.MobPerch;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class PerchAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        LOG.info("Perch Addon loaded");
        Modules.get().add(new MobPerch());
    }

    @Override
    public String getPackage() {
        return "com.example.addon";
    }
}

/*
 * fabric.mod.json (trong src/main/resources) cần có:
 *
 * "entrypoints": {
 *     "meteor": [ "com.example.addon.PerchAddon" ]
 * },
 * "depends": { "meteor-client": "*" }
 */
