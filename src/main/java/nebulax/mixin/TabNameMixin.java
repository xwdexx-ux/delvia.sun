package delvia.mixin;

import delvia.Cosmetics;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

@Mixin(PlayerListHud.class)
public class TabNameMixin {
    @Inject(method = "getPlayerName", at = @At("RETURN"), cancellable = true)
    private void delvia$tabBadge(PlayerListEntry entry, CallbackInfoReturnable<Text> cir) {
        boolean found = Cosmetics.USERS.contains(entry.getProfile().name().toLowerCase(Locale.ROOT));
        // некоторые серверы рисуют таб сами: тогда ищем ник в самой строке
        if (!found) {
            for (String word : cir.getReturnValue().getString().toLowerCase(Locale.ROOT).split("[^a-z0-9_]+")) {
                if (Cosmetics.USERS.contains(word)) {
                    found = true;
                    break;
                }
            }
        }
        if (!found) return;
        var font = new StyleSpriteSource.Font(Identifier.of("delvia", "badge"));
        cir.setReturnValue(Text.empty()
                .append(Text.literal("\uE000").setStyle(Style.EMPTY.withFont(font).withColor(0xFFFFFF)))
                .append(" ")
                .append(cir.getReturnValue()));
    }
}
