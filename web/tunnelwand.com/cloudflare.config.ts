import { defineConfig } from "cf/config";

export default defineConfig({
  worker: {
    name: "tunnelwand",
    compatibilityDate: "2026-12-31",
    assets: { notFoundHandling: "404-page" },
    domains: ["tunnelwand.com", "www.tunnelwand.com"],
  },
});
