package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.List;

/** IO-independent commit protocol. A flush return is deliberately NOT a receipt. */
final class CustodySteps {
  interface Endpoint {
    boolean applied();

    boolean saved() throws IOException;

    void apply();

    void flush() throws IOException;
  }

  interface Journal {
    void advance(int next) throws IOException;

    void retire() throws IOException;
  }

  static void run(int next, boolean restart, List<? extends Endpoint> steps, Journal journal)
      throws IOException {
    if (next < 0 || next > steps.size() || steps.size() < 2)
      throw new IOException("Invalid custody prefix; preserve journal");
    if (restart) {
      boolean gap = false;
      for (var step : steps) {
        if (!step.saved()) gap = true;
        else if (gap)
          throw new IOException("Native receipts are not a durable prefix; preserve WAL");
      }
    }
    // Every prior step was positively read back before this WAL prefix was committed.
    // Reconfirm on restart; missing/unloaded native records are not ownership evidence.
    if (restart)
      for (int i = 0; i < next; i++)
        if (!steps.get(i).saved())
          throw new IOException("Confirmed custody prefix missing; preserve journal");
    if (restart && next == 0 && !steps.get(0).saved()) {
      for (int i = 1; i < steps.size(); i++)
        if (steps.get(i).saved())
          throw new IOException("Non-prefix custody receipts; preserve journal");
      // First debit never persisted. Source remains owner. No payload is minted or debited again.
      journal.retire();
      return;
    }
    for (int i = next; i < steps.size(); i++) {
      var step = steps.get(i);
      if (!(restart && i == 0 && step.saved())) {
        if (!step.applied()) step.apply();
        step.flush();
        if (!step.saved()) throw new IOException("Native save lacks custody receipt; preserve WAL");
      }
      journal.advance(i + 1);
    }
    journal.retire();
  }

  private CustodySteps() {}
}
