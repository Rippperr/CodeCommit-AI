/** Internal accounting shared by the operation manager and transport. */
export class DispatchAttempt {
  #invoked = false

  get invoked() { return this.#invoked }

  static record(attempt: DispatchAttempt) {
    attempt.#invoked = true
  }
}
