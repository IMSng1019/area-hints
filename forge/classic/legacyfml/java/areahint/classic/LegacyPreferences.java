package areahint.classic;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;

/** Forge 将 PlayerPersisted 与玩家一同存盘并在重生时复制。 */
final class LegacyPreferences {
    private static final String DISABLED = "areas_hint.disabled";

    static boolean isDisabled(EntityPlayerMP player) {
        NBTTagCompound data = player.getEntityData();
        return data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10)
                && data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG).getBoolean(DISABLED);
    }

    static void setDisabled(EntityPlayerMP player, boolean disabled) {
        NBTTagCompound data = player.getEntityData();
        if (disabled && !data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10)) {
            data.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        }
        if (data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10)) {
            NBTTagCompound settings = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
            if (disabled) settings.setBoolean(DISABLED, true);
            else settings.removeTag(DISABLED);
        }
    }
}
