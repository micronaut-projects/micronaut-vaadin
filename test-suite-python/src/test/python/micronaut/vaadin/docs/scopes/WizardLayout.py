from com.vaadin.flow.component.html import Div
from com.vaadin.flow.router import RouterLayout


class WizardLayout(Div, RouterLayout):

    def __init__(self):
        super().__init__()
