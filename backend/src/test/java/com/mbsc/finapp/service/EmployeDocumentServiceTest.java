package com.mbsc.finapp.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Nom donné à un document de l'agent (19/12/2026) : « <type> - <nom de l'agent>.<extension> ». */
class EmployeDocumentServiceTest {

    @Test
    void leNomReprendLeTypeEtLAgent() {
        assertThat(EmployeDocumentService.nomDocument("CONTRAT", null, "Claude Mande", "application/pdf"))
            .isEqualTo("Contrat de travail - Claude Mande.pdf");
        assertThat(EmployeDocumentService.nomDocument("CARTE_ONEM", "ignorée", "Pascal TSHINGILA", "image/png"))
            .isEqualTo("Carte ONEM - Pascal TSHINGILA.png");
    }

    @Test
    void pourUnAutreDocumentLaPrecisionRemplaceLeTypeEtLesCaracteresInterditsSontRetires() {
        assertThat(EmployeDocumentService.nomDocument("AUTRE", "acte de mariage", "Claude Mande", "image/jpeg"))
            .isEqualTo("Acte de mariage - Claude Mande.jpg");
        assertThat(EmployeDocumentService.nomDocument("AUTRE", "  ", "A/B: C", "image/webp"))
            .isEqualTo("Autre document - A B C.webp");
    }
}
