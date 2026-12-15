package example.swordapi.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The bot presses keys directly: a held state set as it is (ToggleKeyMapping.setDown would flip toggle
 * sprint/sneak on every press) and clicks counted the way a real key press counts them. */
@Mixin(KeyMapping.class)
public interface KeyMappingAccess {
	@Accessor("isDown")
	void swordapi$setHeld(boolean down);

	@Accessor("clickCount")
	int swordapi$clicks();

	@Accessor("clickCount")
	void swordapi$setClicks(int n);
}
