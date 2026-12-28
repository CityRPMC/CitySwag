package com.olziedev.cityswag.commands.subcommands;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziecommand.v1_3_3.framework.CommandExecutor;
import com.olziedev.olziecommand.v1_3_3.framework.api.FrameworkSubCommand;

public class ReloadCommand extends FrameworkSubCommand {

    public ReloadCommand() {
        super("reload");
        this.setParent("swag");
        this.setDescription("Reload the configuration.");
        this.setPermissions("cityswag.command.reload");
    }

    @Override
    public void onExecute(CommandExecutor cmd) {
        CitySwag.getInstance().reload();
        Utils.send(cmd.getSender(), "reloaded");
    }
}
