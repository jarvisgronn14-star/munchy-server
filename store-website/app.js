(() => {
  const config = window.MUNCHYSMP_STORE_CONFIG || {};
  const storeUrl = (config.tebexUrl || "").trim().replace(/\/$/, "");
  const storeLinks = document.querySelectorAll("[data-store-link]");
  const isValidStoreUrl = /^https:\/\/[a-z0-9.-]+\.tebex\.io$/i.test(storeUrl);

  storeLinks.forEach((link) => {
    if (isValidStoreUrl) {
      link.href = storeUrl;
      link.target = "_blank";
      link.rel = "noopener noreferrer";
    } else {
      link.href = "#store";
      link.addEventListener("click", (event) => {
        event.preventDefault();
        alert("The MunchySMP Tebex store link has not been added yet. Once the Tebex webstore is created, add its public URL in config.js.");
      });
    }
  });

  const address = (config.serverAddress || "").trim();
  const addressEl = document.getElementById("server-address");
  const copyButton = document.getElementById("copy-ip");
  if (addressEl) addressEl.textContent = address && address !== "ADD-YOUR-SERVER-IP" ? address : "Add your server IP";
  if (copyButton) {
    copyButton.addEventListener("click", async () => {
      if (!address || address === "ADD-YOUR-SERVER-IP") {
        alert("Add your Minecraft server address in config.js first.");
        return;
      }
      try {
        await navigator.clipboard.writeText(address);
        copyButton.textContent = "Copied!";
        setTimeout(() => { copyButton.textContent = "Copy address"; }, 1800);
      } catch {
        alert("Could not copy automatically. Server address: " + address);
      }
    });
  }

  const toggle = document.getElementById("menu-toggle");
  const nav = document.getElementById("main-nav");
  if (toggle && nav) {
    toggle.addEventListener("click", () => {
      const open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", String(open));
    });
    nav.querySelectorAll("a").forEach((link) => link.addEventListener("click", () => {
      nav.classList.remove("open");
      toggle.setAttribute("aria-expanded", "false");
    }));
  }

  const year = document.getElementById("year");
  if (year) year.textContent = new Date().getFullYear();
})();
