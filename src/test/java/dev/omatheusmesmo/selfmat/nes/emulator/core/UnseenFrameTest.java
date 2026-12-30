package dev.omatheusmesmo.selfmat.nes.emulator.core;

import dev.omatheusmesmo.selfmat.nes.emulator.core.ppu.Ppu;
import dev.omatheusmesmo.selfmat.nes.emulator.core.rom.InesImage;
import dev.omatheusmesmo.selfmat.nes.emulator.core.rom.RomLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** The cartridge counts frames in its NMI handler and spends the rest of the time in a jump to itself. */
class UnseenFrameTest {

    private static final int HEADER = 16;
    private static final int PRG_SIZE = 32 * 1024;
    private static final int NMI_HANDLER = 0x0100;
    private static final int FRAMES = 30;
    private static final int FRAME_COUNTER = 0x10;
    private static final int MIDDLE_OF_THE_PICTURE = 120 * Ppu.SCREEN_WIDTH;

    private Nes seen;
    private Nes unseen;

    @BeforeEach
    void insertCartridge(@TempDir Path folder) throws IOException {
        byte[] rom = InesImage.build(2, 1, 0, 0);
        put(rom, HEADER,
                0xA9, 0x40, 0x8D, 0x17, 0x40,
                0xA9, 0x80, 0x8D, 0x00, 0x20,
                0x4C, 0x0A, 0x80);
        put(rom, HEADER + NMI_HANDLER,
                0xE6, FRAME_COUNTER,
                0xAD, 0x02, 0x20, 0x85, FRAME_COUNTER + 1,
                0x40);
        put(rom, HEADER + PRG_SIZE - 6, 0x00, 0x81, 0x00, 0x80, 0x00, 0x80);
        String file = Files.write(folder.resolve("waits.nes"), rom).toString();
        seen = new Nes(new RomLoader().loadRom(file));
        unseen = new Nes(new RomLoader().loadRom(file));
    }

    @Test
    @DisplayName("a frame that nobody sees leaves the same memory, registers and clocks")
    void unseenFramesLeaveTheSameState() {
        for (int frame = 0; frame < FRAMES; frame++) {
            seen.runFrame();
            unseen.runFrameUnseen();

            for (int address = 0; address < 0x800; address++) {
                assertEquals(seen.bus().peek(address), unseen.bus().peek(address), "address " + address);
            }
            assertEquals(seen.cpu().registers(), unseen.cpu().registers());
            assertEquals(seen.cpuCycles(), unseen.cpuCycles());
            assertEquals(seen.masterClock(), unseen.masterClock());
        }
        assertNotEquals(0, unseen.bus().peek(FRAME_COUNTER));
    }

    @Test
    @DisplayName("the lines during which the game only waits are left out")
    void waitingLinesAreLeftOut() {
        for (int frame = 0; frame < FRAMES; frame++) {
            seen.runFrame();
            unseen.runFrameUnseen();
        }

        assertNotEquals(0, seen.ppu().frameBuffer()[MIDDLE_OF_THE_PICTURE]);
        assertEquals(0, unseen.ppu().frameBuffer()[MIDDLE_OF_THE_PICTURE]);
    }

    @Test
    @DisplayName("without a listener the APU makes no samples")
    void silentConsoleMakesNoSamples() {
        unseen.apu().setRecording(false);

        unseen.runFrameUnseen();

        assertEquals(0, unseen.apu().drainSamples(new short[1000]));
    }

    private static void put(byte[] rom, int offset, int... values) {
        for (int i = 0; i < values.length; i++) {
            rom[offset + i] = (byte) values[i];
        }
    }
}
