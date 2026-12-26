package dev.munchysmp.core;
import org.bukkit.*;import org.bukkit.command.*;import org.bukkit.entity.Player;import org.bukkit.configuration.file.YamlConfiguration;import java.io.File;
public final class StatsCommand implements CommandExecutor {
 private final MunchySMP plugin; public StatsCommand(MunchySMP p){plugin=p;}
 public boolean onCommand(CommandSender s,Command c,String l,String[] a){if(!(s instanceof Player p)){s.sendMessage("Players only.");return true;}YamlConfiguration shards=YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(),"shards.yml"));int kills=p.getStatistic(Statistic.PLAYER_KILLS),deaths=p.getStatistic(Statistic.DEATHS);long ticks=p.getStatistic(Statistic.PLAY_ONE_MINUTE);long mins=ticks/1200;String time=String.format("%dh %02dm",mins/60,mins%60);p.sendMessage("§5§lYOUR MUNCHYSMP STATS");p.sendMessage("§dMoney: §f"+plugin.money(plugin.economy().balance(p)));p.sendMessage("§dShards: §f"+shards.getLong(p.getUniqueId().toString(),0));p.sendMessage("§dKills: §f"+kills+" §8| §dDeaths: §f"+deaths);p.sendMessage("§dPlaytime: §f"+time);return true;}
}
