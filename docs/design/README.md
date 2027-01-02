# The design in diagrams

Each page answers one question. Start with the first, and stop when you know enough.

1. [The system](1-system.md): what runs, and what happens when a part is down
2. [The code](2-code.md): the layers, the ports and the `Payment` aggregate
3. [A payment, step by step](3-a-payment.md): every way a request can end
4. [Paying safely twice](4-paying-safely-twice.md): repeats, races and reused keys
5. [When things break](5-when-things-break.md): a crash at each step, and who cleans up
6. [The data](6-data.md): tables, states, and where the card number goes
7. [At scale](7-at-scale.md): several gateways, the first bottleneck, and what comes next
8. [The numbers](8-the-numbers.md): what it can handle today, and with the next steps

Why it is built this way is in the [decision records](../decisions).
