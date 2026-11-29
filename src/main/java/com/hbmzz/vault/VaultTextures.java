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

package com.hbmzz.vault;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * The texture names the vault-door renderer samples directly, plus the hook
 * that stitches them into the block atlas.
 *
 * <h3>Why this class exists at all</h3>
 * <p>1.12.2 only stitches textures that some <b>model JSON</b> references: at
 * startup it walks every blockstate and model and registers whatever appears
 * in their {@code textures} blocks. {@link RenderVault} instead calls
 * {@code getAtlasSprite("hbmzz:blocks/...")} at <b>runtime</b>, which no model
 * mentions - so without this hook the atlas never contains them and the lookup
 * silently returns {@code missingno}, the purple/black checkerboard. No error,
 * no log line: the door just renders as a garbled block.</p>
 *
 * <p>Same failure the addon hit with the Tartarus hatch and the train bodies;
 * the fix there - and here - is {@link TextureStitchEvent.Pre}. The names below
 * are also declared in {@code models/block/vault_door.json} so both paths
 * agree, but the explicit registration is the one that actually guarantees it.</p>
 *
 * <h3>Keep the literals in sync</h3>
 * <p>These must match what {@link RenderVault} asks for, character for
 * character, including the {@code blocks/} segment. A name without it resolves
 * to {@code missingno} without complaint.</p>
 */
public final class VaultTextures {

    /** Frame steel: jambs, lintel, sill, hinge barrels, wheel, bolts. */
    public static final String FRAME = "hbmzz:blocks/vault_frame";
    /** The leaf's armour plate (front face). */
    public static final String BODY = "hbmzz:blocks/vault_body";
    /** The leaf's side, end and back faces. */
    public static final String SIDE = "hbmzz:blocks/vault_body_side";

    private VaultTextures() {
    }

    @SubscribeEvent
    public static void onTextureStitch(TextureStitchEvent.Pre event) {
        event.getMap().registerSprite(new ResourceLocation(FRAME));
        event.getMap().registerSprite(new ResourceLocation(BODY));
        event.getMap().registerSprite(new ResourceLocation(SIDE));
    }
}
