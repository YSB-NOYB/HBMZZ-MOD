/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 */
package com.hbmzz.turbine;

import com.hbmzz.HBMZZ;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/**
 * Governor rule for Leafia's modular turbine. Leafia's patched MTCoreTE calls
 * {@link #limit(World)} and {@link #blockSurge(World)} directly, so this class
 * must stay present in every build.
 *
 * <p>Source uses MCP names; ForgeGradle reobfuscates them to the production
 * SRG names at build time. Every public entry point is wrapped in a catch-all
 * so a gamerule/API problem can never propagate into the turbine tick.</p>
 */
public final class TurbineSpeedLimitRule {

    /** Name used by {@code /gamerule speedLimit true|false}. */
    public static final String RULE = "speedLimit";
    /** Name used by {@code /gamerule blockSurge true|false}. */
    public static final String SURGE_RULE = "blockSurge";
    /** RPS ceiling when the rule is enabled. */
    public static final double DEFAULT_LIMIT = 60.0D;
    /** Value reported when the rule is disabled - effectively no limit. */
    public static final double UNLIMITED = 1.0E9D;

    private TurbineSpeedLimitRule() {}

    /** Create the rules on first sight, preserving any saved value. Never throws. */
    public static void registerRule(World world) {
        try {
            if (world == null || world.isRemote) {
                return;
            }
            GameRules rules = world.getGameRules();
            if (rules == null) {
                return;
            }
            if (rules.getString(RULE).isEmpty()) {
                rules.addGameRule(RULE, "true", GameRules.ValueType.BOOLEAN_VALUE);
            }
            if (rules.getString(SURGE_RULE).isEmpty()) {
                rules.addGameRule(SURGE_RULE, "true", GameRules.ValueType.BOOLEAN_VALUE);
            }
        } catch (Throwable broken) {
            if (HBMZZ.logger != null) {
                HBMZZ.logger.warn("Could not register turbine gamerules", broken);
            }
        }
    }

    /** True when the 60 RPS governor should be applied. Never throws. */
    public static boolean enabled(World world) {
        if (world == null) {
            return true;
        }
        try {
            registerRule(world);
            return world.getGameRules().getBoolean(RULE);
        } catch (Throwable broken) {
            return true;
        }
    }

    /** The speed ceiling the modular turbine should use right now. Never throws. */
    public static double limit(World world) {
        try {
            return enabled(world) ? DEFAULT_LIMIT : UNLIMITED;
        } catch (Throwable broken) {
            return DEFAULT_LIMIT;
        }
    }

    /** True when input-surge turbulence should be suppressed. Never throws. */
    public static boolean blockSurge(World world) {
        if (world == null) {
            return false;
        }
        try {
            if (enabled(world)) {
                return false;
            }
            registerRule(world);
            return world.getGameRules().getBoolean(SURGE_RULE);
        } catch (Throwable broken) {
            return false;
        }
    }
}
