/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * See NOTICE.md for third-party provenance.
 */

package com.hbmzz.turbine;

import com.hbmzz.HBMZZ;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Field;

/**
 * Gamerule {@code hbmzzModularTurbineSpeedLimit} - whether the modular turbine
 * keeps CE Addon's 60 RPS governor.
 *
 * <p>The addon caps the machine in two places. {@code MTCoreTE.GOVERNED_RPS}
 * (a public, <em>non-final</em> static) is what {@code getGovernedRPS()} returns
 * and therefore the ceiling of {@code tickSummary.targetRPS}; {@code
 * AddonConfig.governedRPS} is the same number used again by the steam-surge
 * turbulence term. Both are written here by reflection rather than by ASM:
 * there is no transformer in this mod, and a missing addon must be a no-op,
 * not a crash at class load.</p>
 *
 * <p>{@code 1e6} is not arbitrary - it is CE Addon's own
 * {@code EQUILIBRIUM_RPS_LIMIT}, so with the rule off the rotor simply runs at
 * its natural equilibrium (generator load, friction and windage all still
 * apply). The throttle governor needs no special handling: with the target far
 * above the current speed its error is positive and outside the clamping band,
 * so the integral term deliberately stops accumulating - no windup, and
 * switching the rule back on restores normal behaviour immediately.</p>
 *
 * <p>The rule lives on every world but is read from the overworld (dimension
 * 0), because the two fields it drives are process-wide statics and cannot
 * hold a different value per dimension. On a server without an overworld the
 * first loaded world is used.</p>
 */
public final class TurbineSpeedRule {

    public static final String RULE = "hbmzzModularTurbineSpeedLimit";

    private static final String CORE_CLASS =
            "com.leafia.contents.machines.misc.modular_turbine.core.MTCoreTE";
    private static final String CONFIG_CLASS = "com.leafia.settings.AddonConfig";

    /** CE Addon's own equilibrium solver ceiling: effectively "no cap". */
    private static final double UNCAPPED = 1000000.0D;

    private static final TurbineSpeedRule INSTANCE = new TurbineSpeedRule();

    public static TurbineSpeedRule instance() {
        return INSTANCE;
    }

    private Field coreCap;
    private Field configCap;
    private double stockCore = Double.NaN;
    private double stockConfig = Double.NaN;
    private boolean probed;
    private boolean logged;
    private Boolean applied;

    private TurbineSpeedRule() {
    }

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        register(event.getWorld());
    }

    /** Creates the rule on first sight, without overwriting an existing value. */
    public static void register(World world) {
        if (world == null || world.isRemote) {
            return;
        }
        try {
            GameRules rules = world.getGameRules();
            if (rules != null && rules.getString(RULE).isEmpty()) {
                rules.addGameRule(RULE, "true", GameRules.ValueType.BOOLEAN_VALUE);
            }
        } catch (Throwable broken) {
            if (HBMZZ.logger != null) {
                HBMZZ.logger.warn("Could not register gamerule " + RULE, broken);
            }
        }
    }

    /** True when this world keeps the stock 60 RPS cap. */
    public static boolean enabled(World world) {
        if (world == null || world.isRemote) {
            return true;
        }
        try {
            return world.getGameRules().getBoolean(RULE);
        } catch (Throwable ignored) {
            return true;
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        World world = server.getWorld(0);
        if (world == null) {
            return;
        }
        register(world);
        apply(enabled(world));
    }

    /** Resolves and caches the two addon fields; absent addon stays a no-op. */
    private boolean probe() {
        if (probed) {
            return coreCap != null && configCap != null;
        }
        probed = true;
        try {
            Field a = Class.forName(CORE_CLASS).getField("GOVERNED_RPS");
            Field b = Class.forName(CONFIG_CLASS).getField("governedRPS");
            a.setAccessible(true);
            b.setAccessible(true);
            // Snapshot whatever the addon's own config produced, so turning the
            // rule back on restores it exactly - including a custom config value.
            stockCore = a.getDouble(null);
            stockConfig = b.getDouble(null);
            coreCap = a;
            configCap = b;
        } catch (Throwable missing) {
            coreCap = null;
            configCap = null;
            if (!logged && HBMZZ.logger != null) {
                logged = true;
                HBMZZ.logger.info("Modular turbine not installed; " + RULE + " is inactive.");
            }
        }
        return coreCap != null && configCap != null;
    }

    private void apply(boolean limited) {
        if (!probe()) {
            return;
        }
        if (applied != null && applied.booleanValue() == limited) {
            return;
        }
        applied = Boolean.valueOf(limited);
        try {
            coreCap.setDouble(null, limited ? stockCore : UNCAPPED);
            configCap.setDouble(null, limited ? stockConfig : UNCAPPED);
            if (HBMZZ.logger != null) {
                HBMZZ.logger.info("Modular turbine RPS cap {} ({} RPS)",
                        limited ? "on" : "off", limited ? stockCore : UNCAPPED);
            }
        } catch (Throwable broken) {
            if (HBMZZ.logger != null) {
                HBMZZ.logger.warn("Could not apply gamerule " + RULE, broken);
            }
        }
    }

    /** Called from the mod's server-stopping hook, never from the event bus. */
    public void onServerStopped() {
        if (applied != null && !applied.booleanValue()) {
            apply(true);
        }
    }
}
