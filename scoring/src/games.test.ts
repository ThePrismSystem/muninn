import { describe, expect, test } from "vitest";

import { gamesFile, oneGameOneRom, parseDat, slugify } from "./games.js";

const DAT = `<?xml version="1.0"?>
<!DOCTYPE datafile PUBLIC "-//Logiqx//DTD ROM Management Datafile//EN" "http://www.logiqx.com/Dats/datafile.dtd">
<datafile>
  <header><name>Test - Test Console (Parent-Clone)</name></header>
  <game name="Alpha Quest (USA)" id="0001">
    <description>Alpha Quest (USA)</description>
    <rom name="Alpha Quest (USA).3ds" size="1" crc="00000000"/>
  </game>
  <game name="Alpha Quest (Japan)" id="0002" cloneofid="0001" cloneof="Alpha Quest (USA)">
    <description>Alpha Quest (Japan)</description>
  </game>
  <game cloneof="Alpha Quest (USA)" name="Quest of Alpha (Japan)">
    <description>Quest of Alpha (Japan)</description>
  </game>
  <game name="Beta Racer (Europe) (Beta)"><description>x</description></game>
  <game name="Cats &amp; Dogs (World)"><description>x</description></game>
  <game name="Delta&#x2D;Force (Japan)"><description>x</description></game>
  <game name="[BIOS] Nintendo 3DS (World)"><description>x</description></game>
  <game name="Echo (Europe) (Demo)"><description>x</description></game>
  <machine name="Foxtrot (Europe) (Rev 1)"><description>x</description></machine>
  <game name="Foxtrot (USA)"><description>x</description></game>
  <game name="Golf &#38; Tennis (Europe) (Proto 2)"><description>x</description></game>
</datafile>`;

describe("parseDat", () => {
  test("reads names and parents, decoding entities", () => {
    const entries = parseDat(DAT);
    expect(entries).toHaveLength(11);
    expect(entries[1]).toEqual({ name: "Alpha Quest (Japan)", cloneOf: "Alpha Quest (USA)" });
    expect(entries[2]).toEqual({ name: "Quest of Alpha (Japan)", cloneOf: "Alpha Quest (USA)" });
    expect(entries[4]).toEqual({ name: "Cats & Dogs (World)", cloneOf: null });
    expect(entries[10]?.name).toBe("Golf & Tennis (Europe) (Proto 2)");
  });
});

describe("oneGameOneRom", () => {
  test("keeps one title per game, preferring the USA name", () => {
    expect(oneGameOneRom(parseDat(DAT))).toEqual([
      "Alpha Quest",
      "Cats & Dogs",
      "Delta-Force",
      "Foxtrot",
    ]);
  });

  test("prefers World, then Europe, then Japan, then anything", () => {
    const group = (names: string[]) =>
      oneGameOneRom(
        names.map((name, index) => ({ name, cloneOf: index === 0 ? null : (names[0] ?? null) })),
      );
    expect(group(["Zed (Japan)", "Zed World (World)"])).toEqual(["Zed World"]);
    expect(group(["Zed (Korea)", "Zed EU (Europe)", "Zed JP (Japan)"])).toEqual(["Zed EU"]);
    expect(group(["Zed (Korea)", "Zed JP (Japan)"])).toEqual(["Zed JP"]);
    expect(group(["Zed KR (Korea)", "Zed CN (China)"])).toEqual(["Zed KR"]);
  });
});

describe("slugify", () => {
  test("makes ids from titles", () => {
    expect(slugify("Cats & Dogs")).toBe("cats-and-dogs");
    expect(slugify("Pokémon X")).toBe("pokemon-x");
    expect(slugify("  The Legend: Part II!  ")).toBe("the-legend-part-ii");
    expect(slugify("ドラえもん")).toBe("game");
  });
});

describe("gamesFile", () => {
  test("gives repeated slugs a number", () => {
    expect(gamesFile(["X!", "X?", "Y"], "No-Intro: Test (20261201)")).toEqual({
      source: "No-Intro: Test (20261201)",
      games: [
        { id: "x", title: "X!" },
        { id: "x-2", title: "X?" },
        { id: "y", title: "Y" },
      ],
    });
  });
});
