package me.jadenp.notbounties.features.settings.databases;

import me.jadenp.notbounties.utils.DataManager;
import me.jadenp.notbounties.features.settings.ResourceConfiguration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

public class Databases extends ResourceConfiguration {
    @Override
    public YamlConfiguration getConfig() throws IOException {
        var config = new YamlConfiguration();
        try {
            config.load(new File(plugin.getDataFolder(), getPath()));
        } catch (InvalidConfigurationException invalid) {
            throw new IOException("Invalid databases configuration", invalid);
        }
        return config;
    }

    @Override
    protected void loadConfiguration(YamlConfiguration config) {
        DataManager.loadDatabaseConfig(Objects.requireNonNull(config), plugin);
    }

    @Override
    protected String[] getModifiableSections() {
        return new String[]{""};
    } // means all sections

    @Override
    protected String getPath() {
        return "settings/databases.yml";
    }
}
