package dev.brewplanner.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a container screen sits, so the overlay can line up with its slots. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int brewplanner$leftPos();

	@Accessor("topPos")
	int brewplanner$topPos();

	@Accessor("imageWidth")
	int brewplanner$imageWidth();

	@Accessor("imageHeight")
	int brewplanner$imageHeight();
}
