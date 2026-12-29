package texturemaker;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.random.Random;
import org.lwjgl.glfw.GLFW;

public class TextureMaker implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.texturemaker.edit", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.texturemaker"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) open(client);
        });
    }

    // Held item first; with an empty hand, the block face you are looking at.
    private static void open(MinecraftClient client) {
        if (client.player == null || client.world == null) return;
        Sprite sprite = null;
        ItemStack stack = client.player.getMainHandStack();
        if (!stack.isEmpty()) {
            sprite = client.getItemRenderer().getModel(stack, client.world, client.player, 0).getParticleSprite();
        } else if (client.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = client.world.getBlockState(hit.getBlockPos());
            BakedModel model = client.getBlockRenderManager().getModel(state);
            sprite = model.getParticleSprite();
            for (BakedQuad quad : model.getQuads(state, hit.getSide(), Random.create())) {
                sprite = quad.getSprite();
                break;
            }
        }
        if (sprite != null) client.setScreen(new EditorScreen(sprite.getContents().getId()));
    }
}
