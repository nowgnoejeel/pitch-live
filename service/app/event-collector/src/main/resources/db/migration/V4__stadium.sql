-- 팀 화면에 보일 홈구장. 라리가와 프리미어리그 2015/16의 40곳이고, 이름과 수용 인원도 그 시즌의 것이다.
-- 값의 출처와 자료끼리 다른 값은 docs/reference/stadiums.md. 확실하지 않은 수용 인원은 비운다.
CREATE TABLE stadium (
    stadium_id  integer PRIMARY KEY,
    name        text    NOT NULL,
    capacity    integer,
    opened_year integer
);

INSERT INTO stadium VALUES
    (2, 'Old Trafford', 75653, 1910),
    (3, 'Emirates Stadium', 60260, 2006),
    (6, 'Anfield', 44742, 1884),
    (10, 'Stamford Bridge', 41798, 1877),
    (12, 'Goodison Park', 39571, 1892),
    (20, 'King Power Stadium', 32312, 2002),
    (29, 'Britannia Stadium', 27740, 1997),
    (33, 'The Hawthorns', 26850, 1900),
    (37, 'Selhurst Park', 25073, 1924),
    (45, 'Liberty Stadium', 20909, 2005),
    (71, 'Vitality Stadium', 11464, 1910),
    (210, 'Stadium of Light', 48707, 1997),
    (211, 'Villa Park', 42660, 1897),
    (220, 'Carrow Road', 27010, 1935),
    (342, 'Camp Nou', 99354, 1957),
    (344, 'Mestalla', 55000, 1923),
    (345, 'San Mamés', 53289, 2013),
    (346, 'La Rosaleda', 30044, 1941),
    (347, 'Ipurua', 6267, 1947),
    (349, 'Ramón Sánchez Pizjuán', 42500, 1958),
    (350, 'Ciutat de València', 25354, 1969),
    (351, 'RCDE Stadium', 40500, 2009),
    (352, 'Benito Villamarín', 52500, 1929),
    (353, 'Santiago Bernabéu', 81044, 1947),
    (354, 'Coliseum Alfonso Pérez', 17393, 1998),
    (357, 'Gran Canaria', 32392, 2003),
    (361, 'El Madrigal', NULL, 1923),
    (625, 'Vicente Calderón', 54907, 1966),
    (653, 'Balaídos', 29000, 1928),
    (4589, 'Vicarage Road', 21500, 1922),
    (4591, 'St Mary''s Stadium', 32505, 2001),
    (4640, 'Vallecas', 14708, 1976),
    (4656, 'El Molinón', 29029, 1908),
    (4658, 'Riazor', 34600, 1944),
    (4667, 'Nuevo Los Cármenes', NULL, 1995),
    (4674, 'St James'' Park', 52338, 1880),
    (4715, 'Etihad Stadium', 55097, 2002),
    (5043, 'Anoeta', 32076, 1993),
    (99148, 'White Hart Lane', 36284, 1899),
    (115324, 'Boleyn Ground', 35345, 1904);

-- StatsBomb의 경기장 id. stadium에 없는 경기장(월드컵)도 있어 외래 키를 걸지 않는다.
ALTER TABLE match ADD stadium_id integer;
