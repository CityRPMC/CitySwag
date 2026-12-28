package com.olziedev.cityswag.commands;

import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziecommand.v1_3_3.framework.CommandExecutor;
import com.olziedev.olziecommand.v1_3_3.framework.api.FrameworkCommand;

public class SwagCommand extends FrameworkCommand {

    public SwagCommand() {
        super("swag");
        this.setAliases("cityswag");
    }

    @Override
    public void onExecute(CommandExecutor cmd) {
        Configuration.getConfig().getStringList("lang.help").forEach(x -> cmd.getSender().sendMessage(Utils.mini(x)));
    }
}
