# MunchySMP anti-cheat and anti-xray

## Paper anti-xray (included configuration)

Paper's anti-xray is a **server configuration**, not a plugin feature. This project includes `server-config/paper-world-defaults.yml` at the root of the download.

1. Stop your Paper server and back up the server folder.
2. On the server, open `config/paper-world-defaults.yml`. If it does not exist yet, start Paper once, stop it, and then open the generated file.
3. Copy the `anticheat:` section from the included `server-config/paper-world-defaults.yml` into the server's existing file. If it already has an `anticheat:` section, merge the `anti-xray:` keys rather than creating a second `anticheat:` key.
4. Save the file and restart Paper. Check the console for YAML/configuration errors.

The supplied settings enable engine mode 2, which provides stronger ore obfuscation but can use more CPU/network resources. Test mining and performance before opening the server publicly. If your Paper build has changed its config schema, follow its matching documentation: https://docs.papermc.io/paper/ .

## Anti-cheat (recommended separately)

Install a maintained Paper-compatible anti-cheat such as GrimAC from its official project: https://github.com/GrimAnticheat/Grim . Download a release that supports your exact server version, put its JAR in `plugins/`, and restart. Begin with alerts/logging and test on a private server before enabling automatic punishments. `/sus` is only a staff review aid and must not be treated as proof or an automatic ban reason.

Anti-xray hides configured ore blocks from x-ray clients; it does not make every hidden base or chest impossible to find. Keep the server seed private and restrict spectator access.
