# Architecture and network diagrams

Write the components, the links and, if you want, a scenario. ntexup places the nodes, draws the stencils and plays the scenario one hop per click. Everything is built on `graph` (automatic layout), `connector` and the shared flow animation, so classes, reveal cues, reduced motion and layout checks apply.

```tson
graph(graph-layout: orthogonal, edge-routing: rounded, direction: right) {
    zone(name: "dmz", label: "DMZ", color: "#d97706")
    node(kind: "user", name: "pc", label: "Laptop")
    node(kind: "firewall", name: "fw", label: "Firewall", badge: "rule 12")
    node(kind: "server", name: "web", label: "Web", zone: "dmz", then-state: "degraded", then-step: 4)
    connector(from: "pc", to: "fw", protocol: "https", port: 443)
    connector(from: "fw", to: "web", protocol: "http", port: 8080)
    trace("request", step: 1, color: "#2563eb") {
        hop(from: "pc", to: "fw", text: "GET /")
        hop(from: "fw", to: "web", text: "GET /")
    }
}
```

## `node` (stencils)

`node(kind: ..., name: ..., label: ..., sublabel: ..., badge: ..., state: ..., color: ..., encrypted)`. The first string is the label. `name` is what connectors, hops and zones refer to. `label-size`, `sublabel-size` and `badge-size` are factors on the automatic text sizes (`badge-size:0.6` makes the badge 60% as large); whatever the factor, a text wider than the card is shrunk to fit.

Kinds (aliases in brackets): network `router switch load-balancer (lb) gateway (api-gateway) proxy dns dhcp nat cdn internet cloud vpn`; security `firewall (fw) waf ids identity (idp) key (secret)`; compute `server vm container pod function mesh`; data `database (db) cache queue (mq) storage (bucket)`; client `user (client) browser mobile`; platform `monitor log`. An unknown kind draws a tile with its first letter. All pictograms are generic vector drawings.

`state`: `up` (default), `active` (green glow), `degraded` (amber, "!"), `down` (dimmed, red cross), `blocked` (red prohibition), `unknown`. `then-state` with `then-step` changes the state when that click is reached; static output shows the final state.

## Links

A `connector` accepts the network vocabulary: `protocol: "https"` (label, colour by protocol, padlock for encrypted ones), `port`, `bandwidth: "1 Gbps"`, `encrypted` / `encrypted: false`, `bidirectional`, `state: "down" | "degraded" | "blocked"`. An explicit `label`, `color`, arrow or stroke always wins.

## Zones

`zone(name:, label:, color:, parent:, layout:, frame:, sublabel:, badge:)` declares a labelled dashed box by default; `frame: "vm"` draws it as a solid machine card whose header shows `label`, `sublabel` and a `badge` (for specs such as vCPU/RAM/disk), and `layout: "row"` arranges its direct children and nested zones horizontally instead of stacking them vertically; `wrap: N` lays direct vertices out in rows of at most N columns inside the zone. This lets a diagram nest zones, machine frames and application subnodes. Members are normally embedded directly inside the zone, including nested zones, connectors and traces; the reference form (`zone: "name"` on a node, `parent: "name"` on a zone) remains supported. The layout keeps every zone in its own band, so a zone box never covers a vertex of another zone. Nested zones are laid out as compound blocks: top-level zones are ranked along the flow, while subzones inside a parent are stacked inside that parent block and their direct members are placed left-to-right in declaration order. Orthogonal edges between nested zones are routed around node cards through the free channels between rows and columns, so links do not cross the cards. A vertex that names an undeclared zone still gets a box.

```tson
graph(graph-layout: orthogonal, direction: right) {
    zone(name: "cloud", label: "Cloud") {
        node(kind: "server", name: "gh", label: "GitHub")
    }
    zone(name: "carte", label: "Carte", color: "#d97706") {
        zone(name: "rec", label: "Recette") {
            node(kind: "vm", name: "ci", label: "CI")
            node(kind: "vm", name: "app", label: "App")
            connector(from: "ci", to: "app", protocol: "https", port: 443)
        }
    }
    connector(from: "gh", to: "ci", protocol: "https")
}
```

## Layouts

With zones, the automatic layout is zone-major: zones are ranked along the flow by the longest path between zones, the vertices of a zone are ranked by their own links, zones of the same rank are stacked across the flow and every rank is centred. A chain that crosses zones therefore reads as one straight sequence of zone boxes.

### Manual placement

`place: (x, y)` on a `node` pins its centre. A plain number or `N%` is a percentage of the graph box; `N%P` is a percentage of the full page (width for x, height for y), so `place: (50%P, 50%P)` is the centre of the page whatever the size of the graph. It is optional and per node: pinned nodes keep their position, the others stay automatic, zones still wrap their members, and links that touch a pinned node are routed by the connector (set `route` or `via` to steer them).

```tson
graph(node-size: (15, 30)) {
    zone(name: "dmz", label: "DMZ")
    node(kind: "waf", name: "rp", label: "Proxy", zone: "dmz", place: (30, 50))
    node(kind: "server", name: "app", label: "App", place: (70, 50))
    connector(from: "rp", to: "app", protocol: "https")
}
```

`graph-layout`: `hierarchical` (tiers following the edges), `orthogonal` (right-angled links), `circular` (ring), `star` (the vertex with most links in the middle). `direction`: `down`, `up`, `right`, `left`. `node-size`, `node-gap`, `layer-gap` size the drawing.

## Scenarios

`trace("name", step: 1, color: ..., packets: 2, packet: "packet") { hop(from:, to:, text:, result: "blocked", reason:) }` inside the graph. Hop *i* appears on click `step + i`; a packet crosses the link once (static output shows the whole path, packets mid-flight). A hop with `result: "blocked"` (or `timeout`, `denied`) is red and dashed and ends with a cross. Hops follow the declared link between the same two nodes, in either direction. Packet shapes: `packet`, `circle`, `square`, `diamond`, `arrow` (the `flow` property takes the same `shape` and a new `once` option on any line).

## Other views of the same scenario

- `sequence(of: "name")`: message sequence diagram of a trace; messages appear on the same clicks. Declare the graph *before* the sequence on the page.
- `rules(title:, columns: [...], rows: [[...]], hits: [[step, row]], color:)`: a firewall or routing table; the row of the latest reached step is highlighted; `allow` / `deny` cells are coloured.
- `topology("client -> cdn -> lb -> app1, app2 -> db", protocol: "https")`: a whole diagram from one line. `->` chains, `,` lists parallel nodes, `|` starts another chain, `name:kind` forces a kind. Kinds are guessed from names. `graph-layout`, `direction`, `protocol` pass through.

## Limits


Traces and the sequence view find each other through the page: they must be on the same page, graph first. Hops reuse the route of the link between their nodes; a hop between nodes without a declared link gets its own route.
