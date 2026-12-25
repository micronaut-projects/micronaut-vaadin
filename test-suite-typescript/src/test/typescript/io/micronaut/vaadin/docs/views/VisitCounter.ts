// tag::counter[]
import { OneObject } from "java:io.micronaut.context.typescript";
import { UIScope } from "java:io.micronaut.vaadin.annotation";
import { Visits } from "java:io.micronaut.vaadin.docs.views";
import type { int } from "micronaut";

@UIScope // <1>
@OneObject
export class VisitCounter implements Visits {

    private count: int = 0;

    increment(): int {
        return ++this.count;
    }
}
// end::counter[]
