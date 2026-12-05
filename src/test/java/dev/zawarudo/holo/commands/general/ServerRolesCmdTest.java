package dev.zawarudo.holo.commands.general;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerRolesCmdTest {

    private static final String ROLE = "<@&123456789012345678>\n(123456789012345678)\n";

    @Test
    void manyRolesStayWithinEmbedLimitAndNameTheRest() {
        EmbedBuilder builder = new EmbedBuilder().setTitle("Roles of a server with many roles");

        ServerRolesCmd.addRoles(builder, Collections.nCopies(250, ROLE));

        MessageEmbed embed = assertDoesNotThrow(builder::build);
        int shown = embed.getFields().stream().mapToInt(f -> f.getValue().split("\\(").length - 1).sum();
        assertTrue(shown > 0);
        assertEquals("... and " + (250 - shown) + " more", embed.getDescription());
    }

    @Test
    void fewRolesAllShowWithoutNote() {
        EmbedBuilder builder = new EmbedBuilder().setTitle("Roles");

        ServerRolesCmd.addRoles(builder, List.of(ROLE, ROLE));

        MessageEmbed embed = builder.build();
        assertEquals(1, embed.getFields().size());
        assertNull(embed.getDescription());
    }
}
