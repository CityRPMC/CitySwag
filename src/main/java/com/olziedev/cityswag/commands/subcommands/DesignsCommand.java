package com.olziedev.cityswag.commands.subcommands;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.olziecommand.v1_3_3.framework.CommandExecutor;
import com.olziedev.olziecommand.v1_3_3.framework.ExecutorType;
import com.olziedev.olziecommand.v1_3_3.framework.api.FrameworkSubCommand;
import org.bukkit.entity.Player;

public class DesignsCommand extends FrameworkSubCommand {

    public DesignsCommand() {
        super("designs");
        this.setParent("swag");
        this.setDescription("Copy designs.");
        this.setPermissions("cityswag.command.copy");
        this.setExecutorType(ExecutorType.PLAYER_ONLY);
    }

    @Override
    public void onExecute(CommandExecutor cmd) {
        String[] args = cmd.getArguments();
        CitySwag.getMenuManager().getDesignsMenu().show((Player) cmd.getSender(), args.length < 2 ? null : args[1]);
    }
}
