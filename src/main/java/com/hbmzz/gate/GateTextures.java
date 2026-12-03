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

package com.hbmzz.gate;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * The HBM CE Transition Seal textures used by {@link RenderTartarusGate}, plus
 * the hook that guarantees they are in the block atlas.
 *
 * <p>The gate is the CE giant security door turned onto its back: the very
 * same plates, hazard frame and controller, only lying in the floor instead of
 * standing in a wall. Every texture below is HBM's own - nothing is redrawn or
 * recoloured. They are HBM block-atlas sprites, so {@code TextureMap} resolves
 * them by their {@code hbm:blocks/...} names at runtime.</p>
 *
 * <p>HBM's own models already reference most of these, so they normally land
 * in the atlas on their own. Registering them here as well makes the renderer
 * independent of HBM's model loading order and avoids a silent
 * {@code missingno} (purple/black) if a CE build stops referencing one.</p>
 */
public final class GateTextures {

    /** Plain steel hatch plate - the body of each door leaf. */
    public static final String HATCH = "hbm:blocks/seal_hatch_3";
    /** Red/white hazard plate, used for the leaf banding. */
    public static final String HAZARD = "hbm:blocks/seal_hatch";
    /** Yellow/black hazard frame around the whole door. */
    public static final String FRAME = "hbm:blocks/seal_frame";
    /** The controller face at the drive corner. */
    public static final String CONTROLLER = "hbm:blocks/seal_controller";
    /** The yellow circular lock hub. */
    public static final String LOCK = "hbm:blocks/transition_seal";

    private GateTextures() {
    }

    @SubscribeEvent
    public static void onTextureStitch(TextureStitchEvent.Pre event) {
        event.getMap().registerSprite(new ResourceLocation(HATCH));
        event.getMap().registerSprite(new ResourceLocation(HAZARD));
        event.getMap().registerSprite(new ResourceLocation(FRAME));
        event.getMap().registerSprite(new ResourceLocation(CONTROLLER));
        event.getMap().registerSprite(new ResourceLocation(LOCK));
    }
}
