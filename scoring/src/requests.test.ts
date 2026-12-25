import { describe, expect, test } from "vitest";

import { playerRequestSchema, playerRequests, withDrafts } from "./requests.js";
import { device, heldRequest, runExport, testCatalog } from "./testing/fixtures.js";

import type { PlayerRequest } from "./requests.js";
import type { Session } from "@muninn/shared";

const catalog = {
  ...testCatalog(),
  consoles: [
    { id: "3ds", name: "Nintendo 3DS" },
    { id: "switch", name: "Nintendo Switch" },
  ],
};
const VITA = "org.example.vita.next";

function named(name: string): Pick<Session, "app"> {
  return { app: { package: VITA, name, libraries: ["libhook_impl.so"] } };
}

function requests(...sessions: Session[]): PlayerRequest[] {
  return playerRequests(runExport(sessions), catalog);
}

describe("playerRequests", () => {
  test("counts each app's devices, sessions, consoles and versions", () => {
    const at = (day: number) => `2026-12-0${String(day)}T10:00:00.000Z`;
    expect(
      requests(
        heldRequest(1, VITA, { submittedAt: at(1), playerVersion: "0.9.1" }),
        heldRequest(1, VITA, { submittedAt: at(3), playerVersion: "0.9.2" }),
        heldRequest(2, VITA, { submittedAt: at(2), playerVersion: "0.9.1", console: "3ds" }),
      ),
    ).toEqual([
      {
        package: VITA,
        name: "Vita Next",
        consoles: ["3ds", "switch"],
        versions: ["0.9.2", "0.9.1"],
        devices: 2,
        sessions: 3,
      },
    ]);
  });

  test("lists every app, the ones most devices asked for first", () => {
    const one = Array.from({ length: 25 }, (_unused, index) =>
      heldRequest(1, `org.example.app${String(index).padStart(2, "0")}`),
    );
    const listed = requests(...one, heldRequest(1, VITA), heldRequest(2, VITA));
    expect(listed).toHaveLength(26);
    expect(listed.slice(0, 2).map((request) => request.package)).toEqual([
      VITA,
      "org.example.app00",
    ]);
  });

  test("takes the name most devices gave, counting each device once", () => {
    const loud = [1, 2, 3].map(() => heldRequest(1, VITA, named("Zeta")));
    const others = [2, 3].map((number) => heldRequest(number, VITA, named("Vita Next")));
    expect(requests(...loud, ...others)[0]?.name).toBe("Vita Next");
    const tied = [heldRequest(1, VITA, named("Zeta")), heldRequest(2, VITA, named("Alpha"))];
    expect(requests(...tied)[0]?.name).toBe("Alpha");
  });

  test.each([
    ["a link", "[Vita](https://b.example/x)", "Vita (https b.example x)"],
    ["a mention and code", "`Vita` @someone", "Vita someone"],
    [
      "a table cell and a comment",
      "Vita | Next <!-- package: a.b -->",
      "Vita Next -- package a.b --",
    ],
    ["more than 50 characters", "V".repeat(80), "V".repeat(50)],
    ["more than 50 letters of two code units", `A${"𝐕".repeat(60)}`, `A${"𝐕".repeat(49)}`],
    ["other alphabets", "ヴィータ 2+", "ヴィータ 2+"],
    ["nothing readable", "@@@", VITA],
  ])("cuts a name with %s down to plain words", (_name, sent, expected) => {
    expect(requests(heldRequest(1, VITA, named(sent)))[0]?.name).toBe(expected);
  });

  test("lists 5 versions at most, and only those that read as one", () => {
    const versions = ["see https://b.example", "1.0", "1.1", "1.2", "1.3", "1.4", "1.5"];
    const sessions = versions.map((playerVersion, index) =>
      heldRequest(1, VITA, {
        playerVersion,
        submittedAt: `2026-12-0${String(index + 1)}T10:00:00.000Z`,
      }),
    );
    expect(requests(...sessions)[0]?.versions).toEqual(["1.5", "1.4", "1.3", "1.2", "1.1"]);
  });

  test("leaves out hidden sessions and devices, and apps the catalog has", () => {
    const sessions = [
      heldRequest(1, VITA, { status: "hidden" }),
      heldRequest(2, VITA),
      heldRequest(3, "dev.eden.duo"),
      { ...heldRequest(4, VITA), player: "eden-duo", app: null },
    ];
    const exported = { ...runExport(sessions), hiddenDevices: [device(2)] };
    expect(playerRequests(exported, catalog)).toEqual([]);
  });
});

describe("playerRequestSchema", () => {
  const request = {
    package: VITA,
    name: "Vita Next",
    consoles: ["switch"],
    versions: [],
    devices: 1,
    sessions: 1,
  };

  test("takes only a name plainName could have made", () => {
    expect(playerRequestSchema.safeParse(request).success).toBe(true);
    expect(playerRequestSchema.safeParse({ ...request, name: VITA }).success).toBe(true);
    expect(playerRequestSchema.safeParse({ ...request, name: "ヴィータ 2+" }).success).toBe(true);
    for (const name of [
      "[Vita](https://b.example)",
      "Vita @someone",
      "Vita | Next",
      "",
      "V".repeat(51),
    ]) {
      expect(playerRequestSchema.safeParse({ ...request, name }).success, name).toBe(false);
    }
  });
});

describe("withDrafts", () => {
  const request: PlayerRequest = {
    package: VITA,
    name: "Vita Next",
    consoles: ["switch"],
    versions: ["0.9.2", "0.9.1"],
    devices: 1,
    sessions: 1,
  };
  const { players } = catalog;

  test("adds a draft after the catalog's players", () => {
    const drafted = withDrafts(players, [request]);
    expect(drafted.slice(0, -1)).toEqual(players);
    expect(drafted.at(-1)).toEqual({
      id: "vita-next",
      name: "Vita Next",
      kind: "emulator",
      consoles: ["switch"],
      packages: [VITA],
      renderers: ["vulkan"],
      customDrivers: {
        steps: ["TODO: say how to pick a driver in Vita Next"],
        writtenFor: "0.9.2",
      },
    });
    expect(withDrafts(players, [{ ...request, versions: [] }]).at(-1)?.customDrivers).toMatchObject(
      { writtenFor: "TODO" },
    );
  });

  test.each([
    ["a name with no letters a slug takes", "ヴィータ", "org-example-vita-next"],
    ["a player's id", "Eden Duo", "eden-duo-next"],
    ["a reserved id", "Games", "games-next"],
    ["the other reserved id", "Other", "other-next"],
  ])("gives %s an id of its own", (_name, name, id) => {
    expect(withDrafts(players, [{ ...request, name }]).at(-1)?.id).toBe(id);
  });

  test("gives two apps with one name different ids", () => {
    const fork = { ...request, package: "org.example.vita.fork" };
    expect(
      withDrafts(players, [request, fork])
        .slice(-2)
        .map((player) => player.id),
    ).toEqual(["vita-next", "vita-next-fork"]);
  });
});
