// tag::service[]
import { Greeter } from "java:io.micronaut.vaadin.docs.views";
import { Singleton } from "java:jakarta.inject";

@Singleton
export class GreetingService implements Greeter {

    greet(name: string): string {
        return `Hello ${name}`;
    }
}
// end::service[]
