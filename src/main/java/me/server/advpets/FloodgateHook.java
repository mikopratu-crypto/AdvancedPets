package me.server.advpets;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;
import java.util.List;

final class FloodgateHook {
    static String prefix() { return FloodgateApi.getInstance().getPlayerPrefix(); }

    static boolean send(AdvancedPets plugin, Player p, String title, List<PetGUI.Option> options) {
        if (!FloodgateApi.getInstance().isFloodgatePlayer(p.getUniqueId())) return false;
        var form = SimpleForm.builder().title(title);
        options.forEach(o -> form.button(o.label() + (o.lore().isEmpty() ? "" : "\n" + o.lore())));
        form.validResultHandler(res -> Bukkit.getScheduler().runTask(plugin,
                () -> options.get(res.clickedButtonId()).action().run()));
        return FloodgateApi.getInstance().sendForm(p.getUniqueId(), form.build());
    }
}
