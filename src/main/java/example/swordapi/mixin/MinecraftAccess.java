package example.swordapi.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
	/** The click cooldown after a missed attack. */
	@Accessor("missTime")
	int swordapi$missTime();
}
