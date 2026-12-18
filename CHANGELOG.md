# Changelog

All notable changes to LandClaimPlugin are documented in this file.

## [4.0.1] - 2026-12-18

Drop-in update for `4.0.0`: no config or database changes. Update LandClaimPlugin-Economy to `4.0.1` at the same time.

### Fixed
- **Claims lost on load errors:** `SQLProfileDao.getAllProfiles()` and `getProfile()` no longer swallow SQL errors and return partial results. Startup now loads profiles and warps before the plugin finishes enabling, and disables the plugin if loading fails, instead of starting with missing claims that later saves could overwrite.
- **Claims dropped from memory:** removed the 10,000-entry cap on `profileCache`. It is the only in-memory copy of loaded claims, so evicted profiles stopped being protected. `removeAllChunksForProfile` now also clears the profile-ID index.
- **Claim sales:** `transferClaimProfile` always merges the sold claim into the buyer's own profile (creating one if needed), so the buyer's lookups and limits see it and the seller's old profile row is removed.
- **Redis sync between servers:** messages now carry a per-server ID and a server ignores its own. On `INVALIDATE_PROFILE` a server reloads the profile from the database instead of only dropping it; if the reload fails it keeps its local copy.
- **Fire across claim borders:** fire spreading from outside a claim (`BlockIgniteEvent` without a player) and `BlockBurnEvent` are now blocked at claim borders.
- **Raid mode and admin claims:** raid mode no longer opens flags, forces PvP, or allows explosions and hanging-entity breaks inside admin claims.
- **Raid toggle not saved on shutdown:** `/claim admin raid` saves `config.yml` immediately instead of on a background thread.
- **Main-thread stalls:** the claim-limit check for an offline owner now does one cached player lookup instead of one blocking query per claim.
- **Folia thread safety:** `ClaimProfile` collections and permission flag sets use concurrent collections, so region threads can read claims while another thread edits them.

### LandClaimPlugin-Economy 4.0.1
- **Fixed:** a claim can be auctioned again after an earlier auction for it ended (the finished row no longer blocks the unique index).
- **Fixed:** bids, buyouts, and auction endings are compare-and-set on the bid that was read, so a refund always goes to the player who was actually outbid and no bid is lost to a race.
- **Fixed:** market sales and auctions pay the seller only after the claim transfer succeeds. The payout clawback on failed transfers is removed.
- **Fixed:** queued offline payouts are removed from the queue before they are paid, so two servers or a quick relog cannot pay them twice. A rejected deposit is queued again.
- **Fixed:** claim, warp, and invite fees are charged at `HIGHEST` priority, so actions cancelled by other plugins are no longer charged.
- **Fixed:** if the database is unavailable during a tax run, the run is skipped instead of resetting claims' unpaid tax days.
- **Changed:** the tax run reads the whole tax ledger in one query and checks the offline bypass permission only when a tax day is due. Bypassed owners never build up debt.
- **Changed:** `isClaimLocked` (called by core on unclaim) uses one row-existence query instead of building listing and auction objects with name lookups.
- **Changed:** the addon uses core's `FoliaScheduler`; its duplicate copy is removed.
- **Added:** the first automated test, `AuctionManagerTest`, covering bid races, refunds, failed settlement, and re-auctioning.

### Docs
- Redesigned the documentation home page and theme: a live ASCII chunk-map hero, a feature switcher, a permission-trace walkthrough, and restyled search, sidebar, tables, and code blocks.

## [4.0.0] - 2026-11-28

### Added
- **Paper & Folia 1.21.6+ Platform Upgrade (`paper-plugin.yml` & Bootstrapper):**
  - Replaced legacy Bukkit `plugin.yml` and shaded Cloud (`org.incendo.cloud`) with native `paper-plugin.yml` (`api-version: "1.21.6"`, `folia-supported: true`, `has-open-classloader: true`) and `LandClaimBootstrap` registering `/claim` and `/unclaim` via Paper's `LifecycleEvents.COMMANDS` Brigadier API.
  - Added `EconomyBridge` service interface (`ServicesManager`) with `getNextClaimCostFormatted` and `isClaimLocked` hooks, updated `ClaimPluginExpansion` to read costs natively, enforced economy unclaim locks, and distinguished `ADMIN_UNCLAIM` / `SYSTEM` delete reasons cleanly.
- **Native Paper `Dialog` Screens (`ClaimDialogs`):**
  - Added native `1.21.6+` Paper `Dialog` UIs for Claim Settings, Territory Titles, Rename & Owner Alias, Role Setup, single-line text prompts, and confirmations (including `/claim abandon`, `/unclaim all`, ban, kick, transfer, and sell active profile) while routing Bedrock clients cleanly through Geyser forms.
- **Minecraft 1.21.6+ Player Locator Bar Integration (`LocatorBarManager`):**
  - Added `locator_bar_private` claim setting (`locatorBar` config section) to hide players inside privacy-enabled claims via `Attribute.WAYPOINT_TRANSMIT_RANGE` transient stealth modifiers, plus optional claim-hex waypoint color tinting via `LivingEntity#setWaypointColor`.
- **1.21.6–1.21.11+ Gameplay & Grief Protections:**
  - Added `/claim admin raid [on|off|status]` backed by `raid.*` config (`enabled`, `openFlags`, `forcePvp`, `allowExplosions`) to open every claim's chests, doors, trapdoors, fence gates, and redstone (and suspend claim-ban entry blocking/ejection) in one command during raid events.
  - Updated `WorldGuardHook` (`allow-land-claims`) to evaluate `__global__` and region priorities via `ApplicableRegionSet#queryState` (even when `worldguardGap` is `0`), allowing admins to deny `__global__` and allow specific claiming zones.
  - Protected cross-border fluid flow (`BlockFromToEvent`, preventing lava-casting from wilderness or neighboring claims) and cross-border dispenser activation (`BlockDispenseEvent`) in `BlockProtectionListener`, configurable globally via `protection.preventCrossBorderFluidFlow` / `protection.preventCrossBorderDispensers` and per-claim via the `Fluid Flow` toggle (`fluid_flow_enabled`, `fluidFlowToggle`) in `/claim menu settings` (Paper Dialog and Bedrock Chest GUI).
  - Protected `HappyGhast` mounting and harness equipment, `EntityMountEvent` checks, `PlayerShearEntityEvent`, `PlayerOpenSignEvent` (`MODIFY_SIGNS`), Wind Charge `ExplosionResult.TRIGGER_BLOCK` gating, `TNTPrimed` and `AreaEffectCloud` shooter attribution, and namespace-prefixed blocked commands (`/essentials:sethome`).
  - Added zero-snapshot `Block.getState(false)` checks and `DECORATED_POT`, `CHISELED_BOOKSHELF`, `JUKEBOX`, `CRAFTER`, `RESPAWN_ANCHOR`, `LODESTONE`, `VAULT`, `TRIAL_SPAWNER`, and `CREAKING_HEART` mappings in `BlockPermissionResolver`.
  - Added runtime-guarded `CopperGolemProtectionListener` (`ItemTransportingEntityValidateTargetEvent`) plus runtime tag checks for `wooden_shelves`, `copper_chests`, and `copper_golem_statues` on Paper `1.21.9+` while compiling cleanly against `1.21.6+`.
- **Identity Cache & Database Columns (`PlayerLookup`):**
  - Added `PlayerLookup` plus `last_known_name` and `last_seen_at` columns in `lc_players`, eliminating synchronous `Bukkit.getOfflinePlayers()` disk scans across tab-completion, GUIs, warps, web map hooks, and inactivity decay checks.
- **Per-claim TNT & Mob Spawning Toggles:**
  - Added `tnt_enabled` (`false`) and `mob_spawning_enabled` (`true`) per-claim toggles in `/claim menu settings` (natural, spawner, trial spawner, patrol, raid, portal, trap, and reinforcement spawns).
- **Automatic `.bk` Upgrade Backups & Display Options:**
  - Upgrading from `3.4.0` automatically creates `config.yml.bk`, `locales/<message>.yml.bk`, and `menus/<menu>.yml.bk` before migrating flat keys into grouped YAML sections (`configVersion: "4.0.0"`), and exposes `display.actionbarPersistent` (`true` by default; `false` fades the action bar out cleanly between territory/chunk transitions) plus configurable `display.titleFadeInMs`, `titleStayMs`, and `titleFadeOutMs`.

### Changed
- **Direct Paper / Folia Region Schedulers:** Rewrote `FoliaScheduler` without reflection around `GlobalRegionScheduler`, `RegionScheduler`, `EntityScheduler`, and `AsyncScheduler`, and replaced blocking `Thread.sleep` reconnect loops in `RedisManager` with async scheduled retries.
- **Modern `DataComponentTypes` GUIs & Minimap:** Migrated `GuiHelper` and `MinimapManager` off legacy `ItemMeta`, `SkullMeta`, and `MapMeta` to `DataComponentTypes` (`CUSTOM_NAME`, `LORE`, `ENCHANTMENT_GLINT_OVERRIDE`, `TOOLTIP_DISPLAY`, `PROFILE` via `ResolvableProfile`, and `MAP_ID`), with cached item prototypes, tooltip-free border fillers, `ClaimCommand.teleportWarpSafely` async chunk preloading, O(1) `profileByIdMap` lookup in `ClaimManager`, and cached `Color` decoding in `TerritoryMapRenderer`.
- **Grouped `config.yml` & Palette Refresh:** Organized `PluginConfig` and `MessagesConfig` with the minimal palette (`#00E262`, `#E20000`, `#E2B700`, `#A0A0A0`, `#FFFFFF`, `#1F1F1F`) rendered as Adventure Components.

### Fixed
- **Display Entity Leaks, Chunk Loads & Translucent Terrain X-Ray:** Replaced stained-glass sheets in `VisualizationManager` with opaque `*_CONCRETE` corner wireframes and 4-block horizontal rails so water, ice, glass, and portals remain visible, culled spawns to loaded chunks within 64 blocks, and canceled stale tasks per region.
- **Multi-Profile, Pistons, Warps, Role Renames & Listeners:** Fixed `PermissionResolver` ally checks, action bar ownership, `RenameClaimGUI` reset names, cross-border pistons, `UnstuckCommand` cooldowns, `PaginatedGui` stale slot clicks, role map re-keying on rename, `SQLProfileDao.getAllProfiles()` full row hydration, and `CoOwner` V2 default flags.

### Removed
- Removed Bukkit `plugin.yml`, shaded Cloud command framework dependency, legacy `AnvilInputGUI` and `ConfirmationGUI`, legacy `LandClaimPlugin-Economy` reflection fallbacks, unused reflective scheduler code, and dead legacy helpers.

## [3.4.0] - 2026-10-06

### Added
- **Configurable Claim Block Purchase Caps:**
  - Added `maxBonusClaimBlocks` in `config.yml` (hard cap on bonus/bought chunks a player can hold; `0` = unlimited).
  - Added `maxTotalClaimLimit` in `config.yml` (hard cap on total claim allowance including base limit and bonus blocks; `0` = unlimited).
- **Admin Chunk Allowance Management Commands:**
  - Added `/claim admin set chunk <player> <amount>`: Directly set a player's bonus chunk allowance. Supports `0` or positive values, Minecraft selectors (`@p`, `@s`, `@r`, `@a`), reverse argument ordering, and self-granting.
  - Added `/claim admin remove chunk <player> <amount>`: Deduct bonus chunks from a player's allowance, clamped to 0 so players cannot have negative bonus chunks.
  - Added `/claim admin reset chunk [player]`: Reset bonus chunk allowance back to 0 (defaults to self for in-game players).
- **Developer API (`LandClaimAPI`):**
  - Added `setBonusBlocks(UUID playerId, int amount)` to `LandClaimAPI` interface and plugin delegate, allowing addons to directly set bonus allowances.

### Fixed
- **Economy Purchase Limits Enforcement:**
  - Fixed `/claim buy claim`, `/claim buy role`, `/claim buy member`, and `/claim buy warp` executing even when `limitPurchases.enabled` was set to `false` in `LandClaimPlugin-Economy`.
  - Added bounds checking in `/claim buy claim` enforcing `maxBonusClaimBlocks` and `maxTotalClaimLimit` before charging player funds.

## [3.3.0] - 2026-10-01

### Added
- **Combat Tag PvP Claim Protection Bypass:**
  - Actively combat-tagged players temporarily lose claim PvP protection while their combat tag is active (`combatTag.combatTagBypass: true`), preventing them from initiating a fight in the wilderness and running into a claim to hide.
  - Integrated with **DeluxeCombat**, **CombatLogX**, **PvPManager**, and **EternalCombat**.
  - Added robust combat hooks with reflection and Bukkit/Paper API fallbacks.
- **Inactive Claim Auto-Decay & Exemption System:**
  - Added configurable automatic cleanup of inactive claims (`decay.enabled`, `decay.inactiveDays`, `decay.checkIntervalHours`, `decay.onlyCheckOwner`).
  - Claims belonging to players who have been offline longer than `inactiveDays` (default: 14 days) are automatically unclaimed and their profiles cleaned up.
  - Staff and VIP exemption support via permission `landclaim.decay.exempt` and per-player exemption commands.
  - Added `/claim admin decay run` (trigger manual decay sweep).
  - Added `/claim admin decay exempt <player> [true|false]` (toggle or set player exemption).
  - Added `/claim admin decay list` (view all manually exempt players).
  - Added `INACTIVITY_DECAY` reason to `ClaimDeleteEvent`.
  - Added `decay_exempt` database column and automatic migration in `SQLPlayerDao`.

### Fixed
- **Minecraft Entity Selector Resolution (`@s`, `@p`, `@a`, `@r`):**
  - Resolved `IllegalStateException` on Paper servers by scheduling entity selector resolution (`Bukkit.selectEntities`) on the primary server thread.
  - Extracted execution location and executor entity from Brigadier's `CommandSourceStack`, correctly resolving `@s` and `@p` when commands are executed via `/execute at @p ...` or `/execute as @p ...`.

## [3.2.2] - 2026-09-25

### Added
- **Minecraft Entity Selector Support (`@p`, `@s`, `@r`, `@a`):**
  - Added native entity selector support for `/claim admin add chunk`, `/claim admin edit <player>`, `/claim admin trust list <player>`, and `/claim admin trust who <player>`.
  - Added selector resolution directly on the main thread (Folia and Paper safe) using `Bukkit.selectEntities()`.
  - Added selector suggestions (`@p`, `@s`, `@r`, `@a`) in tab completion.
- **Flexible Argument Parsing for `/claim admin add chunk`:**
  - Automatically handles both `<player> <amount>` and `<amount> <player>` orders seamlessly.
  - Supports single-argument self-grant `/claim admin add chunk <amount>` when executed by in-game players.
  - Defaults bonus chunk amount to `1` if omitted (`/claim admin add chunk <player>`).
- **Comprehensive DeluxeMenus & Citizens 2 Documentation:**
  - Added complete setup guide with copy-paste configurations and in-game commands for DeluxeMenus chunk shops and Citizens 2 NPC shopkeepers in both docs and README.

## [3.2.1] - 2026-09-15

### Fixed
- **Admin Command Console Execution & Argument Order:**
  - Fixed `/claim admin add chunk <player> <amount>` failing to execute from server console (such as DeluxeMenus, donation stores, and server console scripts).
  - Aligned `/claim admin add chunk` argument syntax to the documented order `<player> <amount>` instead of the previous reversed order.
  - Enabled console execution for `/claim admin reload` and the root shortcut `/claim reload`.
  - Replaced strict `PlayerSource` restriction on the `/claim` root builder with `Source`, allowing non-player senders for applicable administrative subcommands while preserving player-only restrictions on gameplay and GUI commands.
  - Resolved potential `ClassCastException` by properly handling `CommandSender` instead of forcing `Player` casting in admin handler callbacks.

## [3.2.0] - 2026-09-04

### Added
- **Claim Boundary Chat Notifications:**
  - Added configurable chat notifications upon entering and leaving claim territory (`claimChatNotifications.enabled`).
  - Added personal player toggle command `/claim notify` (alias `/claim chatnotify`) to opt in/out of chat notifications.
  - Added `landclaim.notify` permission node for command access.
  - Formatted messages configurable in `messages.yml` with territory name placeholders (`%claim%`).
- **Server-Wide Visitor Settings Locking:**
  - Added server-wide lock setting `visitorSettings.locked` in `config.yml`.
  - Added configurable server default flags via `visitorSettings.defaultFlags` (e.g. allowing exploration while restricting block breaking/placing).
  - Enforced server default flags during permission resolution when locked, completely bypassing individual profile overrides.
  - Blocked access to `VisitorSettingsGUI` when locked to prevent player confusion.

## [3.1.0] - 2026-09-03

### Added
- **Public Warp Collision Disambiguation Menu:**
  - Added interactive `WarpDisambiguationGUI` dialog when multiple players have a public warp sharing the same name.
  - Enabled `/claim warp <name>` for all players to discover and teleport to public warps.
  - Added direct owner targeting syntax: `/claim warp <owner>:<name>` and `/claim warp <owner> <name>`.
- **Public API Events & Overloads:**
  - Added `WarpPrivacyChangeEvent` (Cancellable) fired whenever a warp is toggled between public and private.
  - Added `ClaimTransferEvent` fired when claim ownership is transferred.
  - Added `WarpCreateEvent` and `WarpDeleteEvent` fired on warp creation and deletion.
  - Added `ClaimMemberAddEvent` and `ClaimTrustAddEvent` (Cancellable) fired when member and trust invites are accepted.
  - Added `LandClaimAPI.transferClaim(UUID, UUID)` and `LandClaimAPI.unclaimAll(UUID)` overloads.

### Fixed
- Fixed bug where public warps could not be reverted to private via `/claim setwarp <name> private`.
- Fixed multi-profile UUID key desync between `ClaimCommand`, `WarpControlPanelGUI`, and `ClaimManager.loadProfiles()`.
- Fixed `/claim setwarp` location check incorrectly rejecting secondary profiles owned by the player.
- Fixed `NullPointerException` on `PublicWarpsGUI` Back button when the player owns no claim profiles.
- Patched combat escape exploit in `PublicWarpsGUI` by enforcing `CombatManager.isInCombat()` checks before teleportation.

## [3.0.0] - 2026-08-30

### Added
- **Radius Claiming & Unclaiming:**
  - Added `/claim radius <1-5>` and `/unclaim radius <1-5>` for bulk area territory expansion and contraction.
  - Automatically respects permission gates, claim limits, world blacklists, WorldGuard boundaries, and adjacency rules.
- **Instant Particle Feedback & Quota Progress:**
  - Dynamic temporary boundary visualization flash upon claiming or unclaiming chunks.
  - Pling/Bass audio feedback for interactive confirmation.
  - Chat quota indicator displaying `<chunks>/<limit>` claimed.
- **Auto-Unclaim Command:**
  - Registered `/unclaim auto` allowing players to unclaim chunks as they move.
- **In-Game Held Territory Map (Minimap):**
  - Live 128×128 pixel radar map rendering directly onto a vanilla `FILLED_MAP` item using Bukkit's `MapView` & `MapRenderer` canvas.
  - Accurate player-centered projection tracking smooth sub-chunk movement across 16×16 blocks.
  - Renders chunk polygons, boundary grid lines, custom profile claim colors (`#RRGGBB`), allies (`#9b59b6`), members/trusted (`#3498db`), foreign claims (`#e74c3c`), and wilderness (`#282c34`).
  - Real-time rotating player cursor (`MapCursor.Type.PLAYER`) and dynamic territory name banner.
  - Interactive right-click zoom toggle between **Overview mode (16×16 chunks)** and **Close Detail mode (8×8 chunks)** with audio feedback.
  - Full **Bedrock / Geyser** support (rendered seamlessly in hand, off-hand, and wall Item Frames).
  - New commands: `/claim minimap`, `/claim map`, `/claim menu map`.
  - New permission: `landclaim.minimap` (default: `true`).
  - Configurable via `minimap` section in `config.yml`.
- **Modrinth Update Checker:**
  - Automated asynchronous update checker querying the Modrinth v2 API on startup (`PAlDTriF`).
  - Interactive MiniMessage join notification with clickable links for server operators/admins with `landclaim.update.notify` permission.
  - Configurable via `updateChecker` section in `config.yml`.
- **Action Bar Display Toggle:**
  - Added `actionbarEnabled` option (default: `true`) to enable/disable claim status and wilderness action bar messages.
- **Java 25 & Paper 26.2+ Compatibility:**
  - Upgraded bytecode target to Java 25 (`release 25`, class file version 69.0) aligned with Paper API `26.2.build.120-stable`.
  - Upgraded `maven-shade-plugin` to `3.6.0` with ASM 9.8 for Java 25 bytecode relocation.

### Changed & Improved
- **Unclaim Command Consolidation:**
  - Unified all unclaiming commands exclusively under `/unclaim` (`/unclaim`, `/unclaim radius <1-5>`, `/unclaim auto`, `/unclaim all [confirm]`).
  - Removed duplicate unclaim subcommands from `/claim`.
- **SQL Error Handling & Transaction Integrity:**
  - Fixed `CompletableFuture` exception propagation in `SQLProfileDao` and `SQLWarpDao` to prevent cache desyncs on rolled-back transactions.
  - Removed redundant queries in `SQLProfileDao.getProfile`.
  - Added safe `Material.getMaterial(...)` fallback in `SQLWarpDao` to prevent server startup crashes on missing/renamed materials.
- **Role Cleanup on Ownership Transfer:**
  - Automatically cleans up member and trusted roles for the new owner upon claim transfer.

### Removed
- **Legacy V1 Code Purge:**
  - Removed dead legacy `Claim.java` and `ChunkSelection.java` models.
  - Removed unused `ClaimDao`, `SQLClaimDao`, `RoleDao`, and `SQLRoleDao`.
  - Removed legacy `claimCache` from `CacheManager` and `INVALIDATE_CLAIM` from `RedisManager`.
  - Removed outdated inventory-based GUI map (`ClaimMapGUI`, `ClaimMapInfoGUI`) in favor of the high-resolution held Territory Map.

## [2.5.0] - 2026-06-19

### Added
- **Per-Claim Ban System:** Owners can now permanently ban a player from entering or interacting with their claim. Banned players lose every flag, are physically pushed back at chunk boundaries, and (if online at the moment of the ban) are teleported outside the claim. Survives server restarts and is independent of role/trust removal. New commands:
  - `/claim ban <player>` — ban a player from your active claim
  - `/claim unban <player>` — reverse a ban
  - `/claim banlist` — list all banned players
  - `landclaim.ban` permission (default `true`)
  - "Ban" button added to the Player Control Panel GUI alongside Kick/Transfer.
- **Geyser 2.x Native Form Support:** Bedrock players now get native Bedrock UI forms (SimpleForm, CustomForm, ModalForm) when the plugin would otherwise prompt them. Reflection-based, no hard Geyser dependency.
  - `AnvilInputGUI` (rename, color, role name, etc.) → CustomForm text input
  - `/claim abandon` → ModalForm confirmation
  - `/unclaim all` → ModalForm confirmation
  - `/claim ban <player>` → ModalForm confirmation
  - Geyser-Spigot and Floodgate added to `soft-depend`. `PluginConfig.geyserForms` (default `true`) master-toggles the form path.
- **Wilderness Protection:** New opt-in `wildernessProtection.enabled` config flips the default behavior so players can no longer build, break, ignite, use buckets/fertilizer, modify signs, open containers, use doors, ride vehicles, or harm/interact with entities in unclaimed chunks. Designed for "clan-only" or "town" servers where building/breaking is restricted to claimed land. Admins (`landclaim.admin`) always bypass. The `wildernessProtection.exceptionWorlds` list lets you exempt specific worlds (e.g. a creative build world). Affects `BlockProtectionListener`, `EntityProtectionListener`, `ItemProtectionListener`, `InteractProtectionListener`, and `VehicleProtectionListener`. New `wilderness-protected` message key.
- **Public Warps:** Claim owners can now publish any of their warps to the server-wide public warps list. The `WarpControlPanelGUI` gains a privacy toggle (lime = "Make Public", gray = "Make Private") that flips the public flag and persists to the `warps` table via a new `is_public` column. New `/claim publicwarps` command and `PublicWarpsGUI` let any player browse every public warp and teleport to it. The `setwarp` command accepts an optional `[public|private]` argument (`/claim setwarp shop public`). New message keys: `warp-made-public`, `warp-made-private`, `publicwarps-no-warps`, `publicwarps-teleported`. New menu config: `menus/PublicWarps.yml`.
- **Wilderness Protection — per-flag denied list:** The previous blanket "deny every flag in wilderness" was too aggressive — players couldn't hunt mobs. The `WildernessProtectionConfig` gains a `deniedFlags` list. The default list contains build / interaction flags only (BLOCK_BREAK, BLOCK_PLACE, BLOCK_IGNITE, USE_BUCKETS, MODIFY_SIGNS, USE_CONTAINERS, USE_DOORS, USE_WORKSTATIONS, etc.). Combat flags (DAMAGE_ANIMALS, DAMAGE_MONSTERS, BREED_ANIMALS, SHEAR_ENTITIES, TRADE_VILLAGERS, FEED_ANIMALS, LEASH_ENTITIES) and PvP are NOT in the default list, so players can still hunt and fight mobs in the wilderness while being blocked from building. Add a flag to the list to deny it; remove to allow it. Matching is case-insensitive.
- **Force-Enabled PvP Config:** New `pvp.forceEnabled` config (default `false`). When set to `true`, `PvpProtectionListener` always allows PvP regardless of the per-claim `pvpEnabled` flag, and `/claim pvp` refuses to toggle with the new `pvp-force-locked` message. Designed for PvP-focused servers that want every claim to have PvP on with no opt-out.
- **Public API for Addons — new methods:**
  - `LandClaimAPI.getAllClaimProfiles()` — every loaded claim profile, for global iteration (tax, leaderboards, server-wide searches).
  - `LandClaimAPI.getClaimById(UUID)` — look up a claim by its profile id.
  - `LandClaimAPI.transferClaim(Player actor, UUID profileId, UUID newOwnerId)` — programmatically reassign ownership. The actor must be the new owner (self-transfer for marketplaces) or have `landclaim.admin`. Used by the official [LandClaimPlugin-Economy](https://github.com/synkfr/LandClaimPlugin-Economy) marketplace and auction flows.
  - `LandClaimAPI.unclaimAll(Player actor, UUID profileId)` — wipe every chunk of a profile in one transaction. The actor must be `null` (system call, e.g. tax auto-unclaim) or have `landclaim.admin`.
  - `LandClaimAPIImpl` now also publishes `INVALIDATE_PROFILE` on Redis sync for both `transferClaimProfile` branches so multi-server networks see marketplace sales on every node immediately.

### Bug Fixes
- **SquareMap markers not appearing after claiming:** The world-name comparison was a strict string equality, but SquareMap's `WorldIdentifier.asString()` can return the namespaced form (`minecraft:overworld`) while `ChunkPosition.world()` stores the plain Bukkit world name. The filter now tolerates namespace prefix and case differences, so newly claimed chunks are visible on the live map.
- **SquareMap silent activation failure:** The original `SquaremapHook` checked for the plugin once and would silently stay inactive if SquareMap loaded after LandClaimPlugin. The hook now (a) listens for `PluginEnableEvent` so it activates when SquareMap enables later, and (b) retries `SquaremapProvider.get()` on the next tick if the API isn't yet registered. `soft-depend` now also includes `squaremap` and `Pl3xMap` so the server orders them ahead of LandClaimPlugin.

## [2.3.0] - 2026-05-29

### Added
- **Dynamic Custom Claim Colors:** Customized claim colors are now automatically applied across scoreboard, PAPI placeholders (`%landclaim_owner%`, `%landclaim_name%`, `%landclaim_profile%`), Spigot action bars, transition titles, and the entire GUI menu system.
- **LuckPerms Separate Permissions:** Added optional granular permission control (`useSeparatePremission = false` by default) to restrict individual GUI menus (`landclaim.menu.<menu>`, `landclaim.menu.*`) and commands.
- **Banned Claim Names Filter:** Added configurable banned word filter to restrict offensive or inappropriate claim names via `banned-claim-name.txt` and `bannedClaimNamesFile` configuration parameter.

### Improvements
- **GUI Ally Invite Selector:** Replaced the old text-based Anvil GUI for inviting allies with a highly intuitive player selector screen (`OnlinePlayerSelectorGUI`), matching the member selection workflow.
- **Tab-Completion for `/claim leave`:** Implemented custom Cloud SuggestionProvider to autocomplete leavable claim names for players.
- **Dynamic Action Bar Refresh:** Action bars and transition titles now instantly update on chunk unclaimed, abandon, and trust status changes without requiring player movement.
- **Trust Consent Flow:** Adding trusted members via the GUI now sends proper trust invitations rather than auto-adding them without consent.

## [2.2.0] - 2026-05-21

### Bug Fixes
- **Multi-Profile Claiming:** Fixed claims always targeting the first profile instead of the active one when Multi-Profile mode is enabled. Root cause: `claimChunk()` and `claimChunks()` used `getProfile(playerId)` which only finds profiles keyed by the player's UUID, not the randomly-generated multi-profile IDs.
- **Multi-Profile Unclaiming:** Fixed `/unclaim` failing for chunks owned by multi-profile profiles due to incorrect ownership check comparing `profileId` with `playerId`.
- **Multi-Profile Abandon:** Fixed `/claim abandon` always deleting the first profile instead of the active one.
- **Blocked Worlds Not Loading:** Fixed `blockWorld` and `blockCmd` lists from `config.yml` not being applied until the first `/claim admin reload`. Changes now take effect immediately on server startup.

### New Commands
- `/claim rename <name>` — Rename your active claim profile via CLI (3-32 alphanumeric characters).
- `/claim color <color>` — Change claim color via CLI using named colors (`red`, `blue`, `lime`, etc.) or hex codes (`#FF5500`). Includes tab-completion for all named colors.
- `/claim visualization <mode>` — Alias for `/claim toggle <mode>`.
- `/claim unclaimall` — Unclaim all chunks and delete your active profile, with two-step confirmation (`/claim unclaimall confirm`).
- `/claim menu settings` — Open claim settings GUI directly.
- `/claim menu members` — Open member management GUI directly.
- `/claim menu roles` — Open role management GUI directly.
- `/claim menu trusted` — Open trusted player management GUI directly.
- `/claim menu visitors` — Open visitor settings GUI directly.
- `/claim menu allies` — Open ally management GUI directly.
- `/claim menu map` — Open claim map GUI directly.
- `/claim menu warps` — Open warp management GUI directly.

### Improvements
- All `/claim menu` subcommands enforce the same permission checks as their GUI button equivalents (`MANAGE_SETTINGS`, `MANAGE_MEMBERS`, `MANAGE_ROLES`).
- Updated `unclaimAllConfirm` message to include a clickable `/claim unclaimall confirm` command.
