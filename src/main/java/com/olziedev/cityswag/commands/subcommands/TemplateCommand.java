package com.olziedev.cityswag.commands.subcommands;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziecommand.v1_3_3.framework.CommandExecutor;
import com.olziedev.olziecommand.v1_3_3.framework.ExecutorType;
import com.olziedev.olziecommand.v1_3_3.framework.api.FrameworkSubCommand;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class TemplateCommand extends FrameworkSubCommand {

    public TemplateCommand() {
        super("template");
        this.setParent("swag");
        this.setAliases("paint");
        this.setDescription("Paint a piece of clothing.");
        this.setPermissions("cityswag.command.design");
        this.setExecutorType(ExecutorType.PLAYER_ONLY);
    }

    @Override
    public void onExecute(CommandExecutor cmd) {
        String[] args = cmd.getArguments();
        Garment garment = args.length < 2 ? null : Arrays.stream(Garment.values())
                .filter(x -> x.id().equalsIgnoreCase(args[1])).findFirst().orElse(null);
        if (garment == null) {
            Utils.send(cmd.getSender(), "unknown-type", "%types%",
                    Arrays.stream(Garment.values()).map(Garment::id).collect(Collectors.joining(", ")));
            return;
        }
        CitySwag.getPaintManager().open((Player) cmd.getSender(), garment);
    }

    @Override
    public List<String> onTabComplete(CommandExecutor cmd) {
        if (cmd.getArguments().length != 2) return List.of();

        return Arrays.stream(Garment.values()).map(Garment::id)
                .filter(x -> x.startsWith(cmd.getArguments()[1].toLowerCase())).collect(Collectors.toList());
    }
}
