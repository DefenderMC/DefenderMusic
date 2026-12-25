# Code from others in this plugin

**JLayer 1.0.1**, the MP3 reader by JavaZoom (javazoom.net), licensed under the GNU LGPL 2.1.

- Only its package `javazoom.jl.decoder` is in the jar, and it is not changed.
- The licence is in [JLayer-LGPL-2.1.txt](src/main/resources/licences/JLayer-LGPL-2.1.txt), and in the jar in the folder `licences`.
- Its source: [jlayer-1.0.1-sources.jar](https://repo1.maven.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1-sources.jar) on Maven Central.
- You can use your own version of JLayer: change the dependency `javazoom:jlayer` in `pom.xml` and build again.

The plugin also uses Paper, PacketEvents and the API of Simple Voice Chat. They are not in the jar.
