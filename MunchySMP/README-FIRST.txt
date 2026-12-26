MUNCHYSMP - FIRST START GUIDE
=============================

This is a ready-to-configure Paper server bundle for Minecraft Java 1.21.11.
It includes the MunchySMP plugin SOURCE, server settings, and setup/start scripts.
The Paper server JAR is downloaded by the setup script on your own computer.

WINDOWS
1. Install Java 21 (64-bit).
2. Right-click setup-server.ps1 and choose Run with PowerShell, or open PowerShell
   in this folder and run: powershell -ExecutionPolicy Bypass -File .\setup-server.ps1
3. If Maven is installed, the script builds and installs the plugin automatically.
   Otherwise use the GitHub Actions build instructions in README.md.
4. Open eula.txt, read https://www.minecraft.net/eula, and change eula=false to
   eula=true only if you agree.
5. Start with start.bat.

LINUX
1. Install Java 21, Python 3, curl, and (for local plugin builds) Maven 3.9+.
2. Run: chmod +x setup-server.sh start.sh
3. Run: ./setup-server.sh
4. Read the Minecraft EULA, then change eula=false to eula=true if you agree.
5. Run: ./start.sh

BEDROCK CROSSPLAY
The base server is Paper (Java). To allow Bedrock clients, download the current
Geyser-Spigot and Floodgate-Spigot plugin JARs from their official project pages,
put them in plugins/, start once, then configure Geyser's UDP port (normally
19132) and firewall/router forwarding. Keep Java server port 25565/TCP open.
Official pages: https://geysermc.org/download and https://geysermc.org/wiki/
Do not expose RCON; configure a strong password if you enable it.

IMPORTANT
- This bundle does not contain a pre-generated world, a pre-downloaded Paper JAR,
  or compiled MunchySMP plugin JAR. The setup script fetches Paper; plugin building
  requires Maven or the included GitHub Actions workflow.
- First launch creates the world and default Paper files.
- Back up the world/ and plugins/ folders before updates.
- Test privately before opening the server to players.
- The plugin has not been compiled or live-server tested here. It is a starter
  implementation, not a finished DonutSMP clone or production-ready network.
