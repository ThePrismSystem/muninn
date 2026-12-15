import { describe, expect, test } from "vitest";

import {
  gamesFile,
  gamesFileJson,
  oncePerId,
  oneGameOneRom,
  parseDat,
  slugify,
  switchTdbTitles,
} from "./games.js";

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
    expect(entries[1]).toEqual({
      name: "Alpha Quest (Japan)",
      cloneOf: "Alpha Quest (USA)",
      categories: [],
    });
    expect(entries[2]).toEqual({
      name: "Quest of Alpha (Japan)",
      cloneOf: "Alpha Quest (USA)",
      categories: [],
    });
    expect(entries[4]).toEqual({ name: "Cats & Dogs (World)", cloneOf: null, categories: [] });
    expect(entries[10]?.name).toBe("Golf & Tennis (Europe) (Proto 2)");
  });

  test("links clones by cloneofid when a DAT gives no cloneof, as DAT-o-MATIC's do", () => {
    const noIntro = `<datafile>
      <game name="Ace Combat 3D (Japan)" id="0002" cloneofid="0001"><description>x</description></game>
      <game name="Ace Combat 3D - Cross Rumble (USA)" id="0001"><description>x</description></game>
      <game name="Orphan (Japan)" id="0003" cloneofid="9999"><description>x</description></game>
    </datafile>`;
    expect(parseDat(noIntro).map((entry) => entry.cloneOf)).toEqual([
      "Ace Combat 3D - Cross Rumble (USA)",
      null,
      null,
    ]);
    expect(oneGameOneRom(parseDat(noIntro))).toEqual(["Ace Combat 3D - Cross Rumble", "Orphan"]);
  });

  test("reads every category an entry gives", () => {
    const tagged = `<datafile>
      <game name="Quiz Trainer (Japan)"><category>Educational</category><category>Games</category></game>
    </datafile>`;
    expect(parseDat(tagged)[0]?.categories).toEqual(["Educational", "Games"]);
    expect(oneGameOneRom(parseDat(tagged))).toEqual(["Quiz Trainer"]);
  });

  test("reads each entry's category, as Redump DATs give one", () => {
    const redump = `<datafile>
      <game name="Gran Turismo (USA)"><category>Games</category><description>x</description></game>
      <game name="Aging Disc DOL (Japan)"><category>Applications &amp; Tools</category></game>
    </datafile>`;
    expect(parseDat(redump)).toEqual([
      { name: "Gran Turismo (USA)", cloneOf: null, categories: ["Games"] },
      { name: "Aging Disc DOL (Japan)", cloneOf: null, categories: ["Applications & Tools"] },
    ]);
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
        names.map((name, index) => ({
          name,
          cloneOf: index === 0 ? null : (names[0] ?? null),
          categories: [],
        })),
      );
    expect(group(["Zed (Japan)", "Zed World (World)"])).toEqual(["Zed World"]);
    expect(group(["Zed (Korea)", "Zed EU (Europe)", "Zed JP (Japan)"])).toEqual(["Zed EU"]);
    expect(group(["Zed (Korea)", "Zed JP (Japan)"])).toEqual(["Zed JP"]);
    expect(group(["Zed KR (Korea)", "Zed CN (China)"])).toEqual(["Zed KR"]);
  });

  test("keeps one spelling per game id, from the most preferred region", () => {
    const entry = (name: string) => ({ name, cloneOf: null, categories: [] });
    expect(
      oneGameOneRom([
        entry("Bust A Groove (Europe)"),
        entry("Bust-A-Groove (USA)"),
        entry("G Darius (Japan)"),
        entry("G. Darius (Europe)"),
      ]),
    ).toEqual(["Bust-A-Groove", "G. Darius"]);
  });

  test("keeps only the Games category when a DAT tags categories", () => {
    const entry = (name: string, category: string | null) => ({
      name,
      cloneOf: null,
      categories: category === null ? [] : [category],
    });
    expect(
      oneGameOneRom([
        entry("Gran Turismo (USA)", "Games"),
        entry("Gran Turismo 2 - The Album (USA) (Bonus PlayStation Disc)", "Bonus Discs"),
        entry("Analog Controller Service Disc (Japan)", "Applications"),
        entry("Official Magazine Disc 1 (Europe)", "Coverdiscs"),
        entry("Untagged (USA)", null),
      ]),
    ).toEqual(["Gran Turismo", "Untagged"]);
  });
});

describe("slugify", () => {
  test("makes ids from titles", () => {
    expect(slugify("Cats & Dogs")).toBe("cats-and-dogs");
    expect(slugify("Pokémon X")).toBe("pokemon-x");
    expect(slugify("  The Legend: Part II!  ")).toBe("the-legend-part-ii");
    expect(slugify("ドラえもん")).toBe("game");
    expect(slugify("Ace Combat - Legacy+")).toBe("ace-combat-legacy-plus");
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

describe("gamesFile ids", () => {
  test("a numbered id never takes another title's id", () => {
    expect(gamesFile(["X", "X!", "X 2"], "test").games.map((game) => game.id)).toEqual([
      "x",
      "x-3",
      "x-2",
    ]);
  });
});

const SWITCH_TDB = `<?xml version="1.0" encoding="UTF-8"?>
<datafile>
  <SwitchTDB version="20261211005200" games="5"/>
  <game name="Alpha Quest (EN)">
    <id>A001A</id><type>Switch</type><region>USA</region>
    <locale lang="EN"><title>Alpha Quest</title><synopsis/></locale>
    <genre>action</genre>
  </game>
  <game name="Alpha Quest (JA)">
    <id>A001B</id><type>Switch</type><region>JPN</region>
    <locale lang="JA"><title>アルファクエスト</title></locale>
    <locale lang="EN"><title> Alpha Quest </title></locale>
    <genre>action</genre>
  </game>
  <game name="Install Tool (EN)">
    <id>A005A</id><type>Switch</type>
    <locale lang="EN"><title>Install Tool</title></locale>
    <genre>demo,sampler,software</genre>
  </game>
  <game name="Bravo Saga Demo (EN)">
    <id>A002A</id><type>eShop</type>
    <locale lang="EN"><title>Bravo Saga Demo</title></locale>
    <genre>role-playing</genre>
  </game>
  <game name="ALPHA: QUEST (EN)">
    <id>A001C</id><type>eShop</type>
    <locale lang="EN"><title>ALPHA: Quest</title></locale>
  </game>
  <game name="Cats (JA)">
    <id>A003A</id><type>eShop</type>
    <locale lang="JA"><title>ねこ</title></locale>
  </game>
  <game name="&quot;Run&quot; &amp; Hide (EN)">
    <id>A004A</id><type>eShop</type>
    <locale lang="EN"><title>&quot;Run&quot; &amp; Hide</title></locale>
    <genre>demonstration-free,action</genre>
  </game>
</datafile>`;

describe("oncePerId", () => {
  test("keeps the first spelling of each id in sorted order", () => {
    expect(oncePerId(["Beta", "alpha", "Alpha"])).toEqual(["alpha", "Beta"]);
  });
});

describe("switchTdbTitles", () => {
  test("keeps each English title once, without demos, tools or other spellings", () => {
    expect(switchTdbTitles(SWITCH_TDB)).toEqual(['"Run" & Hide', "Alpha Quest"]);
  });
});

describe("gamesFileJson", () => {
  test("writes one game per line", () => {
    const file = gamesFile(["Alpha", 'Say "Hi"'], "test");
    expect(gamesFileJson(file)).toBe(
      [
        "{",
        '  "source": "test",',
        '  "games": [',
        '    { "id": "alpha", "title": "Alpha" },',
        '    { "id": "say-hi", "title": "Say \\"Hi\\"" }',
        "  ]",
        "}",
        "",
      ].join("\n"),
    );
    expect(JSON.parse(gamesFileJson(file))).toEqual(file);
  });

  test("writes an empty list on one line", () => {
    expect(gamesFileJson({ source: "test", games: [] })).toBe(
      '{\n  "source": "test",\n  "games": []\n}\n',
    );
  });
});
