package delvia.mixin;

import delvia.Cosmetics;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

@Mixin(PlayerEntity.class)
public class PlayerNameMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void delvia$badge(CallbackInfoReturnable<Text> cir) {
        String nick = ((PlayerEntity) (Object) this).getNameForScoreboard().toLowerCase(Locale.ROOT);
        if (!Cosmetics.USERS.contains(nick)) return;
        var font = new StyleSpriteSource.Font(Identifier.of("delvia", "badge"));
        cir.setReturnValue(Text.empty()
                .append(Text.literal("\uE000").setStyle(Style.EMPTY.withFont(font).withColor(0xFFFFFF)))
                .append(" ")
                .append(cir.getReturnValue()));
    }
}
