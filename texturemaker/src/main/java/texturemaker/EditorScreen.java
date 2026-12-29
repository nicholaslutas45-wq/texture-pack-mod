package texturemaker;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.resource.Resource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class EditorScreen extends Screen {
    private static final String PACK = "MyTexturePack";
    private static final int[] PALETTE = {
            0xFF000000, 0xFFFFFFFF, 0xFF7F7F7F, 0xFFC3C3C3, 0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F,
            0xFF5E7C16, 0xFF3AB3DA, 0xFF3C44AA, 0xFF8932B8, 0xFFF38BAA, 0xFF835432, 0xFF5A3A22, 0xFF169C9C};
    private enum Tool { PENCIL, ERASER, PICK, FILL }

    private final Identifier file;
    private final ArrayDeque<int[]> undo = new ArrayDeque<>();
    private NativeImage image;
    private Tool tool = Tool.PENCIL;
    private int color = 0xFF000000; // ARGB
    private int size, cell, left, top;
    private boolean dirty, confirmClose;
    private String status = "";

    public EditorScreen(Identifier sprite) {
        super(Text.literal(sprite.toString()));
        file = Identifier.of(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
    }

    @Override
    protected void init() {
        if (image == null) load();
        if (image == null) return;
        size = image.getWidth(); // animated textures: first frame only
        cell = Math.max(1, Math.min((height - 40) / size, (width - 220) / size));
        left = (width - cell * size) / 2;
        top = 24;
        int y = 24;
        for (Tool t : Tool.values()) {
            button(t.name(), 10, y, () -> tool = t);
            y += 22;
        }
        button("UNDO", 10, y, this::undo);
        button("SAVE", 10, y + 22, this::save);

        TextFieldWidget hex = new TextFieldWidget(textRenderer, width - 90, 124, 80, 18, Text.literal("Hex"));
        hex.setMaxLength(6);
        hex.setPlaceholder(Text.literal("RRGGBB"));
        hex.setChangedListener(s -> {
            if (s.matches("[0-9a-fA-F]{6}")) color = 0xFF000000 | Integer.parseInt(s, 16);
        });
        addDrawableChild(hex);
    }

    private void button(String label, int x, int y, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y, 70, 20).build());
    }

    private void load() {
        try {
            Optional<Resource> res = client.getResourceManager().getResource(file);
            if (res.isPresent()) {
                try (InputStream in = res.get().getInputStream()) {
                    image = NativeImage.read(in);
                }
            }
        } catch (IOException e) {
            status = "Could not load: " + e.getMessage();
        }
        if (image == null && status.isEmpty()) status = "No texture file found for this one";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, status, width / 2, height - 12, 0xFFFF55);
        if (image == null) return;
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < Math.min(size, image.getHeight()); y++) {
                int px = left + x * cell, py = top + y * cell;
                context.fill(px, py, px + cell, py + cell, (x + y) % 2 == 0 ? 0xFF999999 : 0xFF666666);
                context.fill(px, py, px + cell, py + cell, swap(image.getColor(x, y)));
            }
        }
        for (int i = 0; i < PALETTE.length; i++) {
            int px = width - 90 + (i % 4) * 20, py = 24 + (i / 4) * 20;
            context.fill(px, py, px + 18, py + 18, PALETTE[i]);
        }
        context.fill(width - 90, 148, width - 10, 164, color);
        context.drawTextWithShadow(textRenderer, "Tool: " + tool, width - 90, 170, 0xFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (btn == 0 && image != null) {
            for (int i = 0; i < PALETTE.length; i++) {
                int px = width - 90 + (i % 4) * 20, py = 24 + (i / 4) * 20;
                if (mx >= px && mx < px + 18 && my >= py && my < py + 18) {
                    color = PALETTE[i];
                    return true;
                }
            }
            if (onCanvas(mx, my)) {
                if (tool != Tool.PICK) snapshot();
                use((int) (mx - left) / cell, (int) (my - top) / cell);
                return true;
            }
        }
        return super.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (btn == 0 && image != null && onCanvas(mx, my) && (tool == Tool.PENCIL || tool == Tool.ERASER)) {
            use((int) (mx - left) / cell, (int) (my - top) / cell);
            return true;
        }
        return super.mouseDragged(mx, my, btn, dx, dy);
    }

    private boolean onCanvas(double mx, double my) {
        return mx >= left && my >= top && mx < left + cell * size && my < top + cell * Math.min(size, image.getHeight());
    }

    private void use(int x, int y) {
        if (tool == Tool.PICK) {
            color = swap(image.getColor(x, y)) | 0xFF000000;
            tool = Tool.PENCIL;
            return;
        }
        if (tool == Tool.FILL) fill(x, y, image.getColor(x, y), swap(color));
        else image.setColor(x, y, tool == Tool.ERASER ? 0 : swap(color));
        dirty = true;
        confirmClose = false;
    }

    private void fill(int x, int y, int from, int to) {
        if (from == to) return;
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        while (!queue.isEmpty()) {
            int[] p = queue.pop();
            if (p[0] < 0 || p[1] < 0 || p[0] >= size || p[1] >= Math.min(size, image.getHeight())) continue;
            if (image.getColor(p[0], p[1]) != from) continue;
            image.setColor(p[0], p[1], to);
            queue.add(new int[]{p[0] + 1, p[1]});
            queue.add(new int[]{p[0] - 1, p[1]});
            queue.add(new int[]{p[0], p[1] + 1});
            queue.add(new int[]{p[0], p[1] - 1});
        }
    }

    // NativeImage stores ABGR, the screen uses ARGB.
    private static int swap(int c) {
        return (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16);
    }

    private void snapshot() {
        int w = image.getWidth();
        int[] copy = new int[w * image.getHeight()];
        for (int i = 0; i < copy.length; i++) copy[i] = image.getColor(i % w, i / w);
        undo.push(copy);
        if (undo.size() > 50) undo.removeLast();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        int[] old = undo.pop();
        int w = image.getWidth();
        for (int i = 0; i < old.length; i++) image.setColor(i % w, i / w, old[i]);
        dirty = true;
    }

    private void save() {
        try {
            Path root = client.getResourcePackDir().resolve(PACK);
            Path out = root.resolve("assets").resolve(file.getNamespace()).resolve(file.getPath());
            Files.createDirectories(out.getParent());
            Files.writeString(root.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":34,\"description\":\"My texture pack\"}}");

            // Keep animation settings, or animated textures break.
            Identifier meta = Identifier.of(file.getNamespace(), file.getPath() + ".mcmeta");
            Optional<Resource> res = client.getResourceManager().getResource(meta);
            if (res.isPresent()) {
                try (InputStream in = res.get().getInputStream()) {
                    byte[] bytes = in.readAllBytes();
                    Files.write(out.resolveSibling(out.getFileName() + ".mcmeta"), bytes);
                }
            }
            Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
            image.writeTo(tmp);
            Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);

            var manager = client.getResourcePackManager();
            manager.scanPacks();
            List<String> enabled = new ArrayList<>(manager.getEnabledIds());
            boolean wasOn = enabled.contains("file/" + PACK);
            dirty = false;
            status = "Saved";
            if (wasOn) {
                client.reloadResources();
            } else {
                enabled.add("file/" + PACK);
                manager.setEnabledProfiles(enabled);
                client.options.refreshResourcePacks(manager);
            }
        } catch (IOException e) {
            status = "Save failed: " + e.getMessage();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_Z && hasControlDown() && image != null) {
            undo();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void close() {
        if (dirty && !confirmClose) {
            confirmClose = true;
            status = "Not saved! Press Esc again to discard";
            return;
        }
        if (image != null) image.close();
        super.close();
    }
}
