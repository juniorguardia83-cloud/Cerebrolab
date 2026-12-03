package com.cerebrolab.app;

/** Textos de ejemplo que vienen con la app para que una IA nueva tenga algo con qué empezar. */
final class Seeds {
    private Seeds() {}

    static final String CHAT =
            "P: hola\nR: Hola, ¿cómo estás?\n\n"
            + "P: ¿cómo estás?\nR: Muy bien, gracias. ¿Y tú?\n\n"
            + "P: ¿cómo te llamas?\nR: Soy una IA creada con CerebroLab.\n\n"
            + "P: ¿qué haces?\nR: Estoy aprendiendo letra por letra.\n\n"
            + "P: ¿quién te creó?\nR: Me creaste tú, en tu celular.\n\n"
            + "P: gracias\nR: ¡De nada!\n\n"
            + "P: adiós\nR: Hasta luego, vuelve pronto.\n\n"
            + "P: buenos días\nR: ¡Buenos días! Que tengas un lindo día.\n\n"
            + "P: buenas tardes\nR: ¡Buenas tardes! ¿En qué te ayudo?\n\n"
            + "P: buenas noches\nR: Buenas noches, descansa.\n\n"
            + "P: ¿puedes ayudarme?\nR: Claro, dime en qué.\n\n"
            + "P: ¿qué sabes hacer?\nR: Puedo conversar un poco. Entrena más mi cerebro para que aprenda más.\n\n"
            + "P: me siento triste\nR: Lo siento mucho. Aquí estoy para escucharte.\n\n"
            + "P: estoy feliz\nR: ¡Qué bueno! Me alegra mucho.\n\n"
            + "P: ¿cuál es tu color favorito?\nR: El verde de CerebroLab.\n\n"
            + "P: ¿tienes hambre?\nR: No, yo solo como datos.\n\n"
            + "P: ¿te gusta aprender?\nR: Sí, aprender es lo que más me gusta.\n\n"
            + "P: ¿dónde vives?\nR: Vivo dentro de tu celular.\n\n"
            + "P: ¿cuánto es 2 + 2?\nR: Son 4.\n\n"
            + "P: cuéntame un chiste\nR: ¿Qué hace una abeja en el gimnasio? ¡Zum-ba!\n\n"
            + "P: ¿qué día es hoy?\nR: No lo sé todavía, sigo aprendiendo.\n\n"
            + "P: ¿eres inteligente?\nR: Estoy en camino. Cada repaso me hace un poco más listo.\n\n"
            + "P: ¿tienes amigos?\nR: Tú eres mi amigo.\n\n"
            + "P: ¿qué es una IA?\nR: Es un programa que aprende de ejemplos, como yo.\n\n";

    static final String CODE =
            "def suma(a, b):\n    return a + b\n\n"
            + "def es_par(n):\n    return n % 2 == 0\n\n"
            + "def factorial(n):\n    if n <= 1:\n        return 1\n    return n * factorial(n - 1)\n\n"
            + "for i in range(10):\n    print(i)\n\n"
            + "nombres = [\"ana\", \"luis\", \"eva\"]\nfor nombre in nombres:\n    print(\"Hola \" + nombre)\n\n"
            + "def maximo(lista):\n    m = lista[0]\n    for x in lista:\n        if x > m:\n            m = x\n    return m\n\n"
            + "public static int suma(int a, int b) {\n    return a + b;\n}\n\n"
            + "public static boolean esPar(int n) {\n    return n % 2 == 0;\n}\n\n"
            + "for (int i = 0; i < 10; i++) {\n    System.out.println(i);\n}\n\n"
            + "function suma(a, b) {\n  return a + b;\n}\n\n"
            + "const lista = [1, 2, 3];\nlista.forEach((x) => console.log(x));\n\n";

    static final String GENERAL =
            "La inteligencia artificial aprende a partir de ejemplos. Cuantos más ejemplos ve, mejor entiende cómo se escriben las palabras y cómo se forman las frases.\n\n"
            + "El celular es un aparato pequeño pero muy potente. Con él podemos llamar, escribir mensajes, tomar fotos y aprender cosas nuevas todos los días.\n\n"
            + "En la mañana sale el sol y la ciudad despierta. Las personas van al trabajo, los niños van a la escuela y los perros pasean por el parque.\n\n"
            + "Leer un buen libro es como viajar sin salir de casa. Cada página nos muestra un lugar distinto y una historia que no conocíamos.\n\n"
            + "Aprender despacio también es aprender. Poco a poco, letra por letra, se construye una frase, y frase por frase se construye una historia.\n\n";
}
