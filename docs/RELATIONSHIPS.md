# Cross-table relationships and identity

> Current implementation: [IMPLEMENTATION_GUIDE.md](../../IMPLEMENTATION_GUIDE.md) supersedes earlier atomicity, recovery, key-strategy and deferred-execution claims in this document.


How this platform migrates data whose shape changes on the way across: one source table
becoming several, several becoming one, and many-to-many links that have to be rebuilt
against keys that did not exist when the run started.

Slices 5 and 6 built the config for **one source table paired with one destination table**.
That covers most real migrations. This document covers the rest, and it is the design of
record for slices 6.5, 7 and 8. **Slice 6.5 is now built** — every field named below exists,
is validated on save, and is editable in the wizard; nothing in slices 7 and 8 is.

A later platform review refined three things written below; where it did, the section says so and
`PLATFORM_REVIEW.md` carries the reasoning. In short: `key_strategy` belongs per destination table
rather than per profile, the identity map is also the idempotency ledger and so cannot be dropped
mid-run, and the source side of a mapping is a *dataset* — a table, a join, or a spreadsheet — which
is what keeps Excel from becoming a second engine.

---

## The four shapes

`assertDistinctTablePairs` keys on the *pair*, so the same source table may appear in many
mappings and so may the same destination. All four shapes below are therefore already
expressible as rows; they are not equally supported.

| Shape | Example | Status |
|---|---|---|
| One source → many destinations | `orders` → `orders` + `order_addresses` | **Works today.** One read pass per destination. |
| Many sources → one destination, appending | `customers_2023` + `customers_2024` → `customers` | **Works**, but key collisions are unsolved without §2. |
| Many sources → one destination, widening | `users` + `user_profiles` → `people` | **Does not work properly.** Needs §5. |
| Many-to-many | `student_courses` | Depends on the source shape; see §6. |

Column-level fan-in and fan-out *within* one table pair — `first_name` + `last_name` →
`full_name`, or a delimited column split across several destination columns — is already
handled by the `MERGE` and `SPLIT` mapping types. Do not confuse it with the table-level
problem; nothing below is needed for it.

---

## 1. Why ids cannot be carried across

`WriteMode.INSERT_WITH_IDS` copies the source's key into the destination, which makes every
foreign key a plain `DIRECT` copy — no lookup, no extra query. It is the cheapest correct
answer and should stay the default recommendation **when it applies**.

It stops applying the moment either of these is true:

- the key types differ (`uuid` source, `bigserial` destination, or the reverse);
- two sources feed one destination and their key ranges overlap, so the second insert
  collides on the primary key.

There is no arithmetic that maps a `uuid` onto a `bigint`, and there is no ordering trick
that makes two colliding id spaces stop colliding. Past that point the run must stop
migrating *ids* and start migrating *identity*.

## 2. The business key

Every source row has a tuple that identifies it in data terms rather than storage terms:
`order_number`, `(country_code)`, `(student_code, course_code)`, or at worst
`(email, created_at)`. That tuple survives any key type change, because it is content.

Two new fields on `ProfileTableMapping` carry it:

- **`logical_entity`** — a name such as `customer`. Mappings that produce the same
  conceptual thing share it, even across different source tables or different destination
  tables. This, not the physical table name, is what fan-in and many-to-many resolve against.
- **`source_business_key`** — the source columns that identify one instance of that entity.

These are configuration and belong with the rest of the profile. They are the whole
prerequisite for §3 and §4, which is why they are pulled forward into their own slice ahead
of dry run rather than appearing inside the engine.

## 3. The identity map

A run-scoped table, written as rows are inserted:

```
migration_id_map
  run_id, logical_entity, business_key_hash, business_key_text,
  destination_table, destination_key_json, destination_key_type
```

Insert with `RETURNING`, capture whatever key the destination generated, record it against
the business key. Any later mapping needing a foreign key to that entity reads it here.

**Types stop mattering**, because the destination key is stored as text/json with its
declared type recorded alongside, and cast on write. `uuid` → `bigserial`,
`bigint` → `uuid`, composite natural key → surrogate: one mechanism. The destination type
is authoritative; the source type is never coerced onto it. Composite destination keys are
a json array, which is also why the column is json rather than text.

### Why this is not just `LOOKUP`

`ProfileLookupRule` (§11, built in slice 6) queries the *destination* for a natural key.
That works only when the natural key survived into the destination as a column — and often
it did not, because the migration normalised it away, or the key was composite and half of
it went to a different table. The identity map is captured at write time, so it holds
regardless of what the destination schema kept, and it is a hash lookup instead of a query
per row.

So the lookup rule gains a discriminator rather than a competitor:

- `resolve_via` — `DESTINATION_QUERY` (today's behaviour) or `IDENTITY_MAP`
- `source_entity` — which `logical_entity` to resolve against, for the latter

All five `LookupMissingAction` values keep their meaning. `CREATE_MISSING` becomes more
useful here, since "create the parent and record it in the map" is well defined.

### Cost

One map row per migrated entity row. At ten million rows that is a ten-million-row side
table, indexed on `(run_id, logical_entity, business_key_hash)`. Two mitigations, both
worth building with it:

- only record entities something actually references — the profile knows which
  `logical_entity` values appear in lookup rules, so the rest are never written. **Refined by the
  review:** the map is also what makes a restart idempotent ("has this business key already been
  written?"), so an entity nothing references still needs a row if the run is to be resumable. The
  saving is real but smaller than stated here — it applies only to runs that are never resumed;
- an in-memory LRU in front of the table, since parent lookups are heavily skewed.

Drop the map after a successful run unless failed-record retry (slice 9) still needs it — **after**
success, never mid-run, for the reason above.

## 4. Cycles and the two-phase write

Ordering handles an ordinary parent/child dependency: write the parent table first.
`TableOrderResolver` (slice 8) derives that from the destination foreign-key graph, which
works for fan-out for free — `order_addresses` depends on `orders` in the destination
regardless of which source fed either one.

Ordering cannot handle a cycle: a self-reference such as `employees.manager_id`, or two
tables referencing each other. The answer is a two-phase write — insert with the foreign
key null, then a second `UPDATE` pass filling it from the identity map once every row
exists. That requires the column to be nullable or the constraint to be `DEFERRABLE`, so it
is a per-column decision and not something to infer:

- **`resolve_phase`** on `ProfileColumnMapping` — phase 1 by default, phase 2 to defer.

`TableOrderResolver` should **refuse a cycle rather than pick an order**, and name the
column that would need deferring. An arbitrary order here does not fail loudly; it writes
wrong data.

## 5. Widening: the source join

`users` + `user_profiles` → `people`, where one destination *row* draws columns from two
sources, is the shape that does not work today. Each table mapping is an independent pass
writing only its own columns, so the only expression available is: mapping 1 `INSERT`,
mapping 2 `UPDATE` keyed on something shared. That functions and four things make it a bad
way to live:

1. any `NOT NULL` destination column fed by the second source breaks the first insert;
2. validation (§13) runs per pass, so a `REQUIRED` rule on a pass-2 column fails during
   pass 1 — it cannot see a row that is not finished yet;
3. two round trips per row, plus a keyed lookup on every update;
4. ~~`assertDistinctDestinationColumns` is scoped to a single table mapping, so two mappings
   into the same destination can each claim `email` and neither guard notices.~~ **Fixed** — the
   guard now also checks the other included mappings targeting the same destination table and names
   the one that already claims the column. Left listed because it was one of the four reasons this
   section exists, and because the fix makes the shape safe to configure, not supported to run.

The fix is not more write modes. It is letting one table mapping declare a **joined
source** — a second source table plus a join condition — so the row is composed in one read
and validated once, complete. Shape it like `ProfileLookupRule`: a `profile_source_joins`
row hanging off the table mapping, with join type, target table, and the column pairs.

This has to land **before dry run**, otherwise slice 7 reports validation failures against
half-built rows that were never going to be wrong.

## 6. Many-to-many is three problems

A join table has no identity of its own; its identity *is* the pair. That splits into three
cases of very different difficulty, and calling them all "many-to-many" hides that.

**(a) Source join table → destination join table.** Both foreign key columns are lookups
resolving through the identity map against two different `logical_entity` values. Needs
nothing beyond §3. Extra columns such as `enrolled_on` are ordinary mappings alongside.

**(b) Denormalised source → join table.** `students.courses = 'math,physics,chem'` becoming
three rows in `student_courses`. **Nothing in the model can do this** — every mapping is
strictly one source row to one destination row. It needs an explicit *expand* on the table
mapping: a column, a separator, and one destination row emitted per element with that
element exposed to the column mappings. This multiplies rows, so it changes the engine's
core loop and its progress accounting; it is deliberately a slice 8 feature and not a
transformation step, because `TransformationType` steps are value-to-value by definition.

**(c) Join table → two normalised tables.** Falls out of (a) plus the fan-out mechanics.

## 7. The stateless alternative

Worth checking before building any of §3, because where it applies it is strictly better.

If the destination key is a `uuid` **and you control the destination schema**, derive the
key deterministically from the business key — a UUIDv5 over `logical_entity` plus the
business key. Then there is no map table, no lookup, no ordering constraint for foreign key
resolution at all: a child can compute its parent's id without the parent existing yet.
It is trivially resumable and trivially parallel, which is exactly what the map is not.

The integer analogue is per-entity offsetting (`dest_id = source_id + offset`), which only
holds when both sides are integers and the source ranges are known not to overlap.

If the destination generates its own keys and that cannot be changed, the identity map is
the only correct answer. But the question should be asked first — a `key_strategy` of
`PRESERVE_SOURCE` / `DESTINATION_GENERATED` / `DETERMINISTIC_UUID` / `FROM_SOURCE_COLUMN` makes it
an explicit choice rather than an assumption buried in the engine.

**Refined by the review:** it belongs on the **table mapping**, with the profile-level value as the
default. A single run routinely preserves ids for small reference tables and generates them for the
large ones, and a profile-wide switch cannot express that.

---

## Build order

| Where | What |
|---|---|
| Slice 6.5 (config) | **Built.** `logical_entity`, `source_business_key`, `resolve_via`, `source_entity`, `resolve_phase`, per-table `key_strategy` over a profile-level default, `key_source_column`; `profile_source_joins`; validation and wizard UI. Schema in `database/Slice6_5_Identity.sql` |
| Slice 7 (dry run) | validate business keys are present and unique; report unresolvable lookups and foreign key cycles *before* anything is written |
| Slice 8 (engine) | **Mostly built.** `migration_id_map` with a bounded LRU, the two-phase deferred writer, and cycle refusal in `TableOrderResolver` (built in slice 7) are all done and verified against a bigint-keyed source migrating into a uuid-keyed destination. The **row-expanding reader for §6(b) is not built** - it multiplies rows and so changes the core loop and its progress accounting, and it needs config that does not exist yet (a column and a separator on the table mapping) |

Slice 6.5 is config only and lands before dry run on purpose: slice 7's whole value is
catching these problems without writing, and it cannot catch what the profile has no way to
express.

---

## What slice 6.5 actually settled

Four things came out differently from the sketch above, and the code is the record:

- **`key_strategy` is enforced against `write_mode`.** They describe the same decision about the
  same table — one settles what gets written, the other settles what everything referencing it
  expects to find — so a mapping where they disagree is refused rather than resolved by precedence.
  `PRESERVE_SOURCE` and `INSERT_WITH_IDS` now imply each other.
- **`logical_entity` and `source_business_key` are refused apart.** An entity with no business key
  is a name nothing can resolve through; a business key with no entity identifies nothing.
- **Mappings sharing an entity must agree on the key's arity, not its column names.**
  `customers_2023.email` and `customers_2024.email_address` are the same key seen twice, and the
  hash is over the tuple — so what is checked is the number of parts. A two-part key hashed against
  a one-part key does not miss loudly; it misses on every row.
- **A referenced entity that is merely excluded is an activation blocker, not a save error.**
  Only a name that appears nowhere in the profile is refused outright, because that is a typo and
  nothing else. Working through a profile a table at a time is not.

`ProfileLookupRule.lookup_table`, `match_column` and `return_column` also stopped being NOT NULL,
since an identity-map lookup has no table to search. Hibernate will not drop a NOT NULL of its own
accord, which is what `database/Slice6_5_Identity.sql` is for.
