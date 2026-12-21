from jakarta.inject import Singleton


@Singleton
class GreetingService:

    def greet(self) -> str:
        return "Hello from Micronaut"
