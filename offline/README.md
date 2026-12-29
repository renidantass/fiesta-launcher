# Mapa offline de São Paulo

A malha estadual do IBGE já está em `sp.json`. Os arquivos gerados e o extrato regional ficam fora do Git. Para recriar a base, execute na raiz do projeto com Python 3.9 e curl instalados.

```bash
cd offline
python3.9 -m venv .venv
.venv/bin/python -m pip install osmium==4.4.0 shapely==2.0.7
curl -fL https://download.geofabrik.de/south-america/brazil/sudeste-latest.osm.pbf -o sudeste.osm.pbf
.venv/bin/python gerar.py
cd ..
```

O gerador cria `sp.bin` e `cidades.tsv`. Também é possível copiar os dois arquivos de uma geração anterior para esta pasta. Use sempre o par da mesma geração. O extrato mais recente pode produzir resultados diferentes da base original de 22/12/2026.

O mapa reúne vias, rios selecionados e localidades. O recorte inclui uma margem nas divisas. O índice inclui cidades, vilas e núcleos cadastrados no OSM. Endereços e rotas são delegados ao aplicativo de navegação configurado.

Dados © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), ODbL 1.0. A base derivada distribuída nos assets do APK mantém a mesma licença. Limite estadual © [IBGE, UF 35](https://servicodados.ibge.gov.br/api/v3/malhas/estados/35?formato=application/vnd.geo%2Bjson&qualidade=maxima).
