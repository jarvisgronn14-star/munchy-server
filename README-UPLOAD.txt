MUNCHYSMP CORE 2.1.5 — SHOP + AUTOMATED SPAWNER UPDATE

Upload the contents of this ZIP to the root of your existing GitHub repository, keeping the folders in place:
- .github/workflows/
- MunchySMP/
- server-config/

Allow GitHub to replace matching files. Do not delete your live server JAR yet.

New automated shop-spawner system:
- Right-click a purchased/issued custom spawner to open its purple storage GUI.
- It generates 1–3 random item drops every 30 seconds while its chunk is loaded.
- Stacked spawners generate 1–3 drops per spawner in the stack (up to the existing 10x stack limit).
- Drops are stored in the spawner; use Collect Available Drops to transfer unfiltered items.
- Item Filters mark drops that should not be collected. Filtered items remain stored and can be collected after the filter is turned off.
- Storage and filters are saved in plugins/MunchySMP/automated-spawners.yml.
- The placed custom spawner does not also spawn vanilla mobs, preventing duplicate production.
- Only the owner (or an admin) can open or break the spawner. Breaking it returns the spawner and stored drops.

Build instructions:
1. Open GitHub -> Actions.
2. Run the latest "Build MunchySMP Core" workflow (or wait for the push build).
3. Confirm the workflow succeeds before downloading its artifact.
4. Back up the current plugin JAR and plugins/MunchySMP data before installing the new JAR.

IMPORTANT: This source archive has not been compiled in this preparation environment because Maven is unavailable. The GitHub Actions build is the required compile check. Do not install it unless that build succeeds.
