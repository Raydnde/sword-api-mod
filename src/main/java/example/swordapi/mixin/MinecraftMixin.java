package example.swordapi.mixin;

import example.swordapi.SwordApiMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the bot fights:
 * - losing window focus doesn't open the pause menu;
 * - with chat or the pause menu open it keeps fighting behind it: vanilla runs the keybinds (attacks, hotbar) only
 *   without a screen and parks missTime at 10000 while one is open, so here the keybinds run as they would, at the
 *   same point of the tick, with the attack cooldown carried on.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow
	public Screen screen;
	@Shadow
	public Overlay overlay;
	@Shadow
	public int missTime;

	@Shadow
	protected abstract void handleKeybinds();

	@Shadow
	public abstract boolean isWindowActive();

	@Unique
	private int swordapi$savedMiss;

	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void swordapi$noFocusPause(boolean pauseOnly, CallbackInfo ci) {
		if (SwordApiMod.inControl() && !isWindowActive()) {
			ci.cancel();
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void swordapi$saveMiss(CallbackInfo ci) {
		swordapi$savedMiss = missTime;
	}

	@Inject(method = "tick", at = @At(value = "INVOKE_STRING",
		target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=gameRenderer"))
	private void swordapi$keybindsBehindScreen(CallbackInfo ci) {
		if (SwordApiMod.inControl() && overlay == null && (screen instanceof ChatScreen || screen instanceof PauseScreen)) {
			missTime = swordapi$savedMiss;
			handleKeybinds();
			if (missTime > 0) {
				missTime--;
			}
		}
	}
}
