# MunchySMP Store Website

This is a standalone static website stored in `store-website/`. It does not modify or participate in the Minecraft plugin build.

## Connect Tebex

1. Create your MunchySMP webstore at https://tebex.io/.
2. Add your ranks, crate keys, and other packages in the Tebex control panel.
3. Copy the **public webstore URL** (the address ending in `.tebex.io`).
4. Open `config.js` and set `tebexUrl` to that public URL.
5. Replace `serverAddress` with your Minecraft server address.
6. Commit the changes and publish this folder using a static website host.

The category buttons currently open the Tebex webstore homepage. Once your packages exist, we can connect each category and product card to its exact Tebex category or package URL.

## Important security note

Only the public Tebex webstore URL belongs in browser code. Never put a Tebex secret key, private API credential, payment credential, or webhook secret in `config.js`, HTML, CSS, or JavaScript.

## Preview locally

Open `index.html` in a browser. No build step or Node.js installation is required.

## Separation from the server plugin

All website files live under `store-website/`. Do not add this folder to the Java plugin build. Hosting the website separately means publishing website changes does not replace your Minecraft server JAR.
