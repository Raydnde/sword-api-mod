package example.swordapi.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityAccess {
	/** Ticks since the last swing or item switch (the attack cooldown counter). */
	@Accessor("attackStrengthTicker")
	int swordapi$attackStrengthTicker();
}
