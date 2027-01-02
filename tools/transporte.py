#!/usr/bin/env python3
"""Arma app/src/main/assets/transporte/{colectivos.bin,subte.json} a partir de datos abiertos.

Uso: transporte.py COLECTIVOS.json CARPETA_SUBTE SALIDA
COLECTIVOS.json: OpenStreetMap (ODbL), la respuesta de Overpass a tools/transporte.overpass.
CARPETA_SUBTE: el GTFS del subte de Buenos Aires Data (CC BY 2.5 AR), descomprimido.

colectivos.bin, comprimido con gzip. Los números van como varint, con zigzag si pueden ser negativos; los textos, largo + UTF-8:
  paradas: cantidad, y por cada una lat y lon en 1e-5 grados, como diferencia con la anterior
  líneas: cantidad, y por cada una número, zona y cantidad de ramales
    ramal: nombre, cantidad de tramos (ida y vuelta, y más si falta un pedazo)
      tramo: destino, puntos (cantidad y diferencias), paradas (cantidad y diferencias de índice)
"""
import collections, csv, gzip, io, json, math, re, sys

KX = math.cos(math.radians(34.6)) * 111_320
KY = 110_950


# El archivo del subte viene sin tildes.
NAMES = {"Peru": "Perú", "Saenz Peña": "Sáenz Peña", "Rio de Janeiro": "Río de Janeiro", "San Jose de Flores": "San José de Flores", "Pueyrredon": "Pueyrredón",
         "angel Gallardo": "Ángel Gallardo", "Tronador - Villa Ortuzar": "Tronador - Villa Ortúzar", "Echeverria": "Echeverría", "General San Martin": "General San Martín",
         "Constitucion": "Constitución", "Jose Hernandez": "José Hernández", "Congreso de Tucuman": "Congreso de Tucumán", "Bolivar": "Bolívar", "San Jose": "San José",
         "Entre Rios": "Entre Ríos", "Jose Maria Moreno": "José María Moreno", "Cordoba": "Córdoba", "Inclan": "Inclán", "Ana Maria Janer": "Ana María Janer",
         "Ntra. Sra. de Fatima": "Nuestra Señora de Fátima", "Fernandez de la Cruz": "Fernández de la Cruz", "Ana Diaz": "Ana Díaz", "Centro Civico": "Centro Cívico",
         "Larrazabal": "Larrazábal", "Nicolas Descalzi": "Nicolás Descalzi"}
# Los de la señalización: el archivo trae un celeste y un azul que casi no se ven sobre el mapa.
COLORS = {"A": "#35BDEB", "B": "#E8302F", "C": "#2F63D9", "D": "#12A865", "E": "#8E3FC4", "H": "#FFD400", "Premetro": "#F39A2B"}


def rows(path):
    with open(path, encoding="utf-8-sig") as f:
        yield from csv.DictReader(f)


def simplify(pts, tol):
    """Douglas-Peucker en metros."""
    if len(pts) < 3:
        return pts
    xy = [(p[1] * KX, p[0] * KY) for p in pts]
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    todo = [(0, len(pts) - 1)]
    while todo:
        a, b = todo.pop()
        (ax, ay), (bx, by) = xy[a], xy[b]
        dx, dy = bx - ax, by - ay
        size = dx * dx + dy * dy
        best, at = tol, -1
        for i in range(a + 1, b):
            px, py = xy[i][0] - ax, xy[i][1] - ay
            t = max(0, min(1, (px * dx + py * dy) / size)) if size else 0
            d = math.hypot(px - t * dx, py - t * dy)
            if d > best:
                best, at = d, i
        if at > 0:
            keep[at] = True
            todo += [(a, at), (at, b)]
    return [p for p, k in zip(pts, keep) if k]


class Out(io.BytesIO):
    def num(self, n):
        while n > 127:
            self.write(bytes([n & 127 | 128]))
            n >>= 7
        self.write(bytes([n]))

    def signed(self, n):
        self.num(n * 2 if n >= 0 else -n * 2 - 1)

    def text(self, s):
        b = s.encode()
        self.num(len(b))
        self.write(b)

    def spots(self, pts):
        self.num(len(pts))
        a = b = 0
        for lat, lon in pts:
            y, x = round(lat * 1e5), round(lon * 1e5)
            self.signed(y - a)
            self.signed(x - b)
            a, b = y, x


def chain(ways):
    """Une los tramos de un recorrido en orden; devuelve más de una línea si en el mapa hay un hueco."""
    out, line = [], []
    for i, way in enumerate(ways):
        ids = way["nodes"]
        pts = [(n, (g["lat"], g["lon"])) for n, g in zip(ids, way["geometry"]) if g]
        after = set(ways[i + 1]["nodes"]) if i + 1 < len(ways) else set()
        if ids[0] == ids[-1] and len(ids) > 2:
            # Rotonda: se entra por donde terminó el tramo anterior y se sale donde empieza el siguiente.
            ring = pts[:-1]
            start = next((k for k, p in enumerate(ring) if line and p[0] == line[-1][0]), 0)
            ring = ring[start:] + ring[:start] + [ring[start]]
            end = next((k for k, p in enumerate(ring) if k and p[0] in after), len(ring) - 1)
            pts = ring[:end + 1]
        elif line and pts[-1][0] == line[-1][0]:
            pts.reverse()
        elif not (line and pts[0][0] == line[-1][0]) and pts[0][0] in after and pts[-1][0] not in after:
            pts.reverse()
        if line and pts[0][0] == line[-1][0]:
            line += pts[1:]
        else:
            if line:
                out.append(line)
            line = pts
    if line:
        out.append(line)
    return [[p[1] for p in l] for l in out if len(l) > 1]


def tidy(s):
    s = re.sub(r"\s*→\s*", " – ", s)
    s = re.sub(r"\s+", " ", s).strip(" -–")
    return re.sub(r"\bBº", "Barrio", s)


def buses(path):
    """[path]: respuesta de Overpass con las relaciones route=bus, sus calles (out skel geom) y sus paradas (ver tools/transporte.overpass)."""
    data = json.load(open(path))
    print("OpenStreetMap al", data["osm3s"]["timestamp_osm_base"])
    nodes, ways, routes = {}, {}, []
    for e in data["elements"]:
        if e["type"] == "node":
            nodes[e["id"]] = (e["lat"], e["lon"])
        elif e["type"] == "way":
            ways[e["id"]] = e
        else:
            routes.append(e)
    lines, skipped = {}, []
    for r in sorted(routes, key=lambda r: r["id"]):
        t = r["tags"]
        net = t.get("network", "")
        zone = re.sub(r"^(Municipal - |Partido de )", "", net) if re.match("Municipal|Partido", net) else ""
        zone = {"Lujan": "Luján", "San Andres de Giles": "San Andrés de Giles"}.get(zone, zone)
        m = re.match(r"(?:(?:Línea|Linea|Colectivo)\s+|(?=Trambus))([^:]+?)\s*(?::\s*(.+))?$", t.get("name", ""))
        if not m:
            skipped.append(t.get("name") or str(r["id"]))
            continue
        number, _, label = m[1].partition(" - ")
        # En La Plata la línea es un punto cardinal y el número es el ramal.
        side = re.match(r"(Norte|Sur|Este|Oeste)\s+(.+)", number)
        if side:
            number, zone, label = side[1], "La Plata", " ".join(x for x in (side[2], label) if x)
        mixed = re.match(r"(\d+)(?:\s+|(?=\D))(.+)$", number)
        if mixed:
            number, label = mixed[1], " ".join(x for x in (mixed[2], label) if x)
        drawn = chain([ways[x["ref"]] for x in r["members"] if x["type"] == "way" and x["ref"] in ways and not x["role"].startswith("platform")])
        if not drawn:
            skipped.append(t["name"])
            continue
        def at(kind):
            return [x["ref"] for x in r["members"] if x["type"] == "node" and x["role"].startswith(kind) and x["ref"] in nodes]
        stops = max(at("stop"), at("platform"), key=len)
        line = lines.setdefault((number.strip(), zone), collections.OrderedDict())
        branch = line.setdefault((t.get("ref") or label or str(r["id"]), label), [])
        branch.append((t.get("to", ""), tidy(m[2] or (t["from"] + " – " + t["to"] if "from" in t and "to" in t else "")), [simplify(p, 7) for p in drawn], stops))
    print("sin usar:", skipped)
    order = sorted(lines, key=lambda k: (int(re.match(r"\d*", k[0])[0] or 9999), k[0], k[1]))
    used = sorted({s for l in lines.values() for w in l.values() for x in w for s in x[3]}, key=lambda s: (round(nodes[s][0], 2), nodes[s][1]))
    index = {s: i for i, s in enumerate(used)}
    out = Out()
    out.spots([nodes[s] for s in used])
    out.num(len(order))
    for key in order:
        out.text(key[0])
        out.text(key[1])
        out.num(len(lines[key]))
        for (_, label), way in sorted(lines[key].items()):
            desc = way[0][1]
            out.text("%s · %s" % (label, desc) if label and desc else label or desc)
            pieces = [(head, pts, ids if i == 0 else []) for head, _, drawn, ids in way for i, pts in enumerate(drawn)]
            out.num(len(pieces))
            for head, pts, ids in pieces:
                out.text(head)
                out.spots(pts)
                out.num(len(ids))
                last = 0
                for s in ids:
                    out.signed(index[s] - last)
                    last = index[s]
    every = [x for l in lines.values() for w in l.values() for x in w]
    print(len(order), "líneas,", sum(len(l) for l in lines.values()), "ramales,", len(every), "sentidos,", sum(len(x[2]) > 1 for x in every), "con huecos,",
          sum(not x[3] for x in every), "sin paradas,", len(used), "paradas,", sum(len(p) for x in every for p in x[2]), "puntos")
    print(" ".join(k[0] + ("(" + k[1] + ")" if k[1] else "") for k in order))
    return gzip.compress(out.getvalue(), 9, mtime=0)


def subte(src):
    route = {r["route_id"]: r for r in rows(src + "/routes.txt")}
    shapes = collections.defaultdict(list)
    for r in rows(src + "/shapes.txt"):
        shapes[r["shape_id"]].append((int(r["shape_pt_sequence"]), float(r["shape_pt_lat"]), float(r["shape_pt_lon"])))
    stop = {r["stop_id"]: r for r in rows(src + "/stops.txt")}
    seen = collections.defaultdict(list)
    for r in rows(src + "/stop_times.txt"):
        seen[r["trip_id"]].append((int(r["stop_sequence"]), r["stop_id"]))
    lines = collections.OrderedDict()
    done = set()
    # Primero la ida; de la vuelta solo interesan las estaciones que atienden un único sentido, como Pasco.
    for t in sorted(rows(src + "/trips.txt"), key=lambda t: t["direction_id"]):
        if (t["route_id"], t["direction_id"]) in done:
            continue
        done.add((t["route_id"], t["direction_id"]))
        r = route[t["route_id"]]
        name = "Premetro" if r["route_short_name"].startswith("PM") else r["route_short_name"]
        line = lines.setdefault(name, {"id": name, "color": COLORS[name], "ink": "#141418" if name in ("A", "H", "Premetro") else "#FFFFFF", "name": r["route_long_name"], "ways": [], "stops": []})
        if name == "Premetro":
            line["name"] = "Saguier - Centro Cívico y General Savio"
        shape = name + "0" if name != "Premetro" else t["shape_id"]  # Un viaje de la A figura con el trazado de la E.
        if t["direction_id"] == "0":
            line["ways"].append([[round(y, 5), round(x, 5)] for y, x in simplify([p[1:] for p in sorted(shapes[shape])], 3)])
        for _, s in sorted(seen[t["trip_id"]]):
            p = stop[stop[s]["parent_station"]] if stop[s]["parent_station"] else stop[s]
            title = p["stop_name"].strip()
            row = [NAMES.get(title, title), round(float(p["stop_lat"]), 5), round(float(p["stop_lon"]), 5)]
            if row not in line["stops"]:
                line["stops"].append(row)
    out = [lines[k] for k in sorted(lines, key=lambda k: (len(k), k))]
    for l in out:
        print(l["id"], l["name"], l["color"], [len(w) for w in l["ways"]], len(l["stops"]), " ".join(s[0] + "," for s in l["stops"]))
    return json.dumps(out, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    bus, sub, out = sys.argv[1:]
    data = buses(bus)
    open(out + "/colectivos.bin", "wb").write(data)
    text = subte(sub)
    open(out + "/subte.json", "w").write(text)
    print(len(data), len(text.encode()))
