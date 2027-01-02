#!/usr/bin/env python3
"""Arma app/src/main/assets/transporte/{colectivos.bin,subte.json} a partir de datos abiertos (GTFS).

Uso: transporte.py CARPETA_COLECTIVOS CARPETA_SUBTE SALIDA
CARPETA_COLECTIVOS: routes, trips, shapes y stops .txt del GTFS, y st.txt: stop_times de un solo viaje por recorrido.

colectivos.bin, comprimido con gzip. Los números van como varint, con zigzag si pueden ser negativos; los textos, largo + UTF-8:
  paradas: cantidad, y por cada una lat y lon en 1e-5 grados, como diferencia con la anterior
  líneas: cantidad, y por cada una número, zona y cantidad de ramales
    ramal: nombre, cantidad de sentidos
      sentido: destino, puntos (cantidad y diferencias), paradas (cantidad y diferencias de índice)
"""
import collections, csv, gzip, io, json, math, re, sys

MUNIS = {"LMTZ": "La Matanza", "LDZM": "Lomas de Zamora", "TIGR": "Tigre", "MERL": "Merlo", "ALBR": "Almirante Brown", "LANU": "Lanús",
         "LPLA": "La Plata", "GNSM": "San Martín", "SIDR": "San Isidro", "SMIG": "San Miguel", "MORN": "Morón", "QUIL": "Quilmes",
         "AVEL": "Avellaneda", "JUNI": "Junín", "ITUZ": "Ituzaingó"}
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


def tidy(s):
    s = re.sub(r"\s+", " ", s).strip(" -")
    for a, b in ((r"\bPza\.", "Plaza"), (r"\bPque\.", "Parque"), (r"\bEst\.", "Estación"), (r"\bPte\.", "Puente"), (r"\bCement\.", "Cementerio"),
                 (r"\bTerm\.", "Terminal"), (r"\bHosp\.", "Hospital"), (r"\bCdad\.", "Ciudad"), (r"\bCno\.", "Camino"), (r"\bBº", "Barrio"),
                 (r"\bAerop\.", "Aeropuerto"), (r"\bUniv\.", "Universidad"), ("Constitucíon", "Constitución"), (r"\bLanus\b", "Lanús")):
        s = re.sub(a, b, s)
    return re.sub(r"\s+", " ", s)


def buses(src):
    shapes = collections.defaultdict(list)
    for r in rows(src + "/shapes.txt"):
        shapes[r["shape_id"]].append((int(r["shape_pt_sequence"]), float(r["shape_pt_lat"]), float(r["shape_pt_lon"])))
    first = {}
    for r in rows(src + "/trips.txt"):
        first.setdefault(r["shape_id"], r)
    stops = {r["stop_id"]: (float(r["stop_lat"]), float(r["stop_lon"])) for r in rows(src + "/stops.txt")}
    seen = collections.defaultdict(list)
    with open(src + "/st.txt") as f:
        for line in f:
            c = line.split(",")
            seen[c[0]].append((int(c[4]), c[3]))
    ways = collections.defaultdict(list)
    for sid, t in first.items():
        pts = simplify([p[1:] for p in sorted(shapes[sid])], 7)
        ways[t["route_id"]].append((t["direction_id"], tidy(t["trip_headsign"]), pts, [s for _, s in sorted(seen[t["trip_id"]]) if s in stops]))
    lines = {}
    for r in rows(src + "/routes.txt"):
        long, short = r["route_long_name"], r["route_short_name"]
        m = re.match(r"(JN|JP|JM)([A-Z]+?)(\d+.*|NORTE|SUR|ESTE|OESTE|AZUL|ROJA|VERDE)$", long)
        zone = MUNIS[m[2]] if m[1] == "JM" else ""
        name = m[3].lstrip("0")
        name = name.capitalize() if name.isalpha() else re.sub(r"(\d)([A-Z]+)$", lambda x: x[1] + (x[2] if len(x[2]) == 1 else " " + x[2].capitalize()), name)
        # Del código del ramal queda lo que distingue: "60J" -> "J".
        num = re.match(r"\d*", name)[0]
        code = short[len(num):] if num and short.startswith(num) else short
        desc = tidy(re.sub(r"^%s\s*-\s*" % re.escape(code), "", r["route_desc"]))
        line = lines.setdefault((name, zone), [])
        if ways[r["route_id"]]:
            line.append((code, desc, sorted(ways[r["route_id"]])))
    order = sorted(lines, key=lambda k: (int(re.match(r"\d*", k[0])[0] or 9999), k[0], k[1]))
    used = sorted({s for l in lines.values() for _, _, w in l for x in w for s in x[3]}, key=lambda s: (round(stops[s][0], 2), stops[s][1]))
    at = {s: i for i, s in enumerate(used)}
    out = Out()
    out.spots([stops[s] for s in used])
    out.num(len(order))
    for key in order:
        out.text(key[0])
        out.text(key[1])
        out.num(len(lines[key]))
        for code, desc, way in sorted(lines[key]):
            out.text("%s · %s" % (code, desc) if code and desc else desc or code)
            out.num(len(way))
            for _, head, pts, ids in way:
                out.text(re.sub(r"^a ", "", head))
                out.spots(pts)
                out.num(len(ids))
                last = 0
                for s in ids:
                    out.signed(at[s] - last)
                    last = at[s]
    print(len(order), "líneas,", sum(len(l) for l in lines.values()), "ramales,", len(used), "paradas,", sum(len(x[2]) for l in lines.values() for _, _, w in l for x in w), "puntos")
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
