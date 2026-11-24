# Math
This branch dedicated mathematics our fan

# Circuit of regulator 

<img width="480" height="375" alt="1ZU4NN06lIfDJK1kiUSfgWpvzPWW1O64cROpXcPg4BySkdVVBqW_3pbYv3_KALh8rUfgtOHmaERsS81bz3zSVOmo" src="https://github.com/user-attachments/assets/98b0acff-da25-4d45-800d-649ae908add1" />

The feedback signal enters the regulator, passes through three parts and goes to the output.

# Gain factor
<img width="480" height="375" alt="PID_Compensation_Animated_1" src="https://github.com/user-attachments/assets/ef0ccd49-3612-48b6-9023-43eb59bd03a5" />

Visual representation of proportional, integral and differential gain factor.

# Code to realization gain factor

<img width="800" height="206" alt="7iYMnkTUKffnDtR7bj32p-K7cYHg72ZmkKdeUc58rLSSd7OcRuQ7qSc9E4HQljAp8-VvH1AvIu8ES0bQi1IXPlB-" src="https://github.com/user-attachments/assets/1bdd57b6-2fc4-4d09-abdd-74ec22da7466" />

1) The proportional part (err) shows the current difference between the engine speed and the set speed.
2) The differential part (D) looks at the difference between the current discrepancy and the discrepancy for the previous period, divided by the period itself - how much the error increases or decreases over time.
3) The integral part shows the total difference between all achieved levels and the set one.
* We want all the parts to be equal to 0
