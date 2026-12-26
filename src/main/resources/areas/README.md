# Areas that come with Boxed

Each folder here is an area pack, written by `/boxadmin areas export <area>` (it is put in
`plugins/BentoBox/addons/Boxed/export/<area>`). Copy that folder here and build: every
server that runs the jar gets the area at its next start, with the land exactly as it was
made. A server is only given a pack once, so an admin who removes the area keeps it removed.

A pack holds `area.yml` (what `areas.yml` says about the area), `files/` (its structures
file and, unless left out, its blueprints) and `land/` (its land, packed).
