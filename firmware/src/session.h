#pragma once
#include <Arduino.h>
#include <vector>
#include "storage.h"

// Selezione dei mazzi: vuota = tutti (misto).
// Un mazzo selezionato include i suoi sottomazzi ("Padre::Figlio").
std::vector<int64_t> &selection();
void selectionLoad();
void selectionSave();
bool deckSelected(int64_t deckId);
String selectionLabel();

// Coda della sessione costruita da indice + registro.
void sessionRebuild();
int sessionRemaining();
void sessionCounts(int &n, int &l, int &r);
const CardMeta *sessionCurrent();
// Risposta: ease 1..4. Registra e avanza.
bool sessionAnswer(uint8_t ease, uint32_t ms);
bool sessionSkip();
bool sessionUndo();
int sessionDoneToday();
// Conteggio carte rimaste per un mazzo (sottomazzi inclusi)
int deckRemaining(int64_t deckId);
