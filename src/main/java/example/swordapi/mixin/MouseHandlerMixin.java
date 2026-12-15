package example.swordapi.mixin;

import example.swordapi.SwordApiMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the bot fights, it aims: moving the mouse doesn't turn the player (the API checks that each state shows
 * exactly the aim it sent). The mouse also counts as grabbed, as on the client the bot was trained with. */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void swordapi$turn(double dt, CallbackInfo ci) {
		if (SwordApiMod.inControl() && Minecraft.getInstance().screen == null) {
			ci.cancel();
		}
	}

	@Inject(method = "isMouseGrabbed", at = @At("HEAD"), cancellable = true)
	private void swordapi$grabbed(CallbackInfoReturnable<Boolean> cir) {
		if (SwordApiMod.inControl() && Minecraft.getInstance().screen == null) {
			cir.setReturnValue(true);
		}
	}
}
