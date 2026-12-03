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

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * The heavy door sounds shared by the bank vault and the laid-flat seal gate.
 *
 * <p>Both doors used to clank with {@code BLOCK_IRON_DOOR_*} - a thin household
 * hinge noise that is nothing like a twenty-six-block steel blast door. HBM CE
 * already ships the right sounds and, crucially, registers them under stable
 * names in its {@code sounds.json}. Looking them up by that name through the
 * sound registry - rather than reflecting on an {@code HBMSoundHandler} field -
 * means this keeps working across CE builds that rename the Java field, and
 * falls back to a vanilla clank on a bare install where the names are absent.</p>
 */
public final class GateSounds {

    private GateSounds() {
    }

    /** Open: the big sliding seal, a long hydraulic grind. */
    public static final String OPEN_NAME = "hbm:block.door.transitionseal";
    /** Close: the heavy blast door seating with a thud. */
    public static final String CLOSE_NAME = "hbm:block.door.wgh_big_stop";

    /**
     * Plays a door sound at a block, or a vanilla fallback if the CE sound is
     * not registered in this install.
     */
    public static void play(World world, BlockPos pos, boolean open, float volume, float pitch) {
        SoundEvent event = resolve(open ? OPEN_NAME : CLOSE_NAME);
        if (event == null) {
            event = open ? net.minecraft.init.SoundEvents.BLOCK_IRON_DOOR_OPEN
                         : net.minecraft.init.SoundEvents.BLOCK_IRON_DOOR_CLOSE;
        }
        world.playSound((EntityPlayer) null, pos, event, SoundCategory.BLOCKS, volume, pitch);
    }

    /** Looks a sound event up by name, returning null when it is not present. */
    private static SoundEvent resolve(String name) {
        try {
            return net.minecraftforge.fml.common.registry.ForgeRegistries.SOUND_EVENTS
                    .getValue(new ResourceLocation(name));
        } catch (Throwable missing) {
            return null;
        }
    }
}
