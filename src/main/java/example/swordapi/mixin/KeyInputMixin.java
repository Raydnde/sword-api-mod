package example.swordapi.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import example.swordapi.SwordApiMod;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the bot fights, the player's own presses of the keys it plays (movement, jump, sneak, sprint, attack, use,
 * hotbar, swap, drop) don't reach the game, where they would fight its inputs. Chat, F-keys, the toggle key work. */
@Mixin(KeyMapping.class)
public class KeyInputMixin {
	@Inject(method = "click", at = @At("HEAD"), cancellable = true)
	private static void swordapi$click(InputConstants.Key key, CallbackInfo ci) {
		if (SwordApiMod.blocksKey(key)) {
			ci.cancel();
		}
	}

	@Inject(method = "set", at = @At("HEAD"), cancellable = true)
	private static void swordapi$set(InputConstants.Key key, boolean down, CallbackInfo ci) {
		if (SwordApiMod.blocksKey(key)) {
			ci.cancel();
		}
	}
}
