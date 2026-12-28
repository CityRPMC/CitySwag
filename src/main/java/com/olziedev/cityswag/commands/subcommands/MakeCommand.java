package com.olziedev.cityswag.commands.subcommands;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziecommand.v1_3_3.framework.CommandExecutor;
import com.olziedev.olziecommand.v1_3_3.framework.ExecutorType;
import com.olziedev.olziecommand.v1_3_3.framework.api.FrameworkSubCommand;
import org.bukkit.entity.Player;

import java.util.Arrays;

public class MakeCommand extends FrameworkSubCommand {

    public MakeCommand() {
        super("make");
        this.setParent("swag");
        this.setDescription("Register your painting as a design.");
        this.setPermissions("cityswag.command.design");
        this.setExecutorType(ExecutorType.PLAYER_ONLY);
    }

    @Override
    public void onExecute(CommandExecutor cmd) {
        String[] args = cmd.getArguments();
        String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        if (name.isEmpty()) {
            Utils.send(cmd.getSender(), "syntax", "%syntax%", "/swag make <name>");
            return;
        }
        int max = Configuration.getConfig().getInt("settings.max-name-length");
        if (name.length() > max) {
            Utils.send(cmd.getSender(), "name-too-long", "%max%", String.valueOf(max));
            return;
        }
        CitySwag.getPaintManager().finish((Player) cmd.getSender(), name);
    }
}
